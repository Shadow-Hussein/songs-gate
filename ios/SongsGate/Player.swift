import AVFoundation
import MediaPlayer
import SongsGateCore
import UIKit

/// Plays the queue with AVPlayer, sound only: no video layer is ever attached and video tracks
/// are switched off, so video files play as sound, also in the background. Used on the main thread.
final class Player: ObservableObject {
    private let library: Library
    private let av = AVPlayer()
    private var timeObserver: Any?
    private var endObserver: NSObjectProtocol?
    private var statusObserver: NSKeyValueObservation?

    @Published private(set) var queue = PlayQueue()
    @Published private(set) var isPlaying = false
    @Published private(set) var position: Double = 0
    @Published private(set) var duration: Double = 0
    @Published private(set) var repeatMode: RepeatMode
    /// A short message for the user, such as a song that can't play here.
    @Published var notice: String?

    private struct Snapshot {
        let queue: PlayQueue
        let position: Double
        let playing: Bool
    }

    private var undoSnapshot: Snapshot?

    init(library: Library) {
        self.library = library
        let d = UserDefaults.standard
        repeatMode = RepeatMode(rawValue: d.string(forKey: "repeat") ?? "") ?? .off
        queue.shuffle = d.bool(forKey: "shuffle")
        av.allowsExternalPlayback = false
        timeObserver = av.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.5, preferredTimescale: 600), queue: .main) { [weak self] t in
            guard let self else { return }
            self.position = t.seconds.isFinite ? t.seconds : 0
            if let d = self.av.currentItem?.duration, d.isNumeric { self.duration = d.seconds }
        }
        setUpRemoteCommands()
        NotificationCenter.default.addObserver(
            forName: AVAudioSession.interruptionNotification, object: nil, queue: .main
        ) { [weak self] n in
            guard let self, let raw = n.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  AVAudioSession.InterruptionType(rawValue: raw) == .began else { return }
            self.isPlaying = false
            self.updateNowPlaying()
        }
    }

    var currentRow: TrackRow? { queue.current.flatMap { library.row($0) } }
    var upNextRows: [TrackRow] { queue.upNext.compactMap { library.row($0) } }

    // MARK: starting

    /// Plays `rows` from the song `startId` (or the first, or a random one with shuffle).
    /// Songs whose file isn't on this iPhone yet are left out.
    func play(_ rows: [TrackRow], startId: String? = nil) {
        let playable = rows.filter { library.isPresent($0) }
        guard !playable.isEmpty else {
            notice = "These songs aren't on this iPhone yet. Sync with your PC first."
            return
        }
        var index = playable.firstIndex { $0.id == startId } ?? 0
        if startId == nil && queue.shuffle { index = Int.random(in: 0..<playable.count) }
        queue.start(playable.map(\.id), at: index)
        load(play: true)
    }

    /// Play next (right after the current song) or add to queue (after everything queued).
    func enqueue(_ rows: [TrackRow], next: Bool) {
        let ids = rows.filter { library.isPresent($0) }.map(\.id)
        guard !ids.isEmpty else { return }
        let wasEmpty = queue.isEmpty
        queue.enqueue(ids, next: next)
        if wasEmpty { load(play: true) }
        notice = ids.count == 1 ? (next ? "Plays next" : "Added to the queue") : (next ? "\(ids.count) songs play next" : "\(ids.count) songs added to the queue")
    }

    // MARK: controls

    func toggle() {
        if isPlaying {
            av.pause()
            isPlaying = false
        } else if av.currentItem != nil {
            activateSession()
            av.play()
            isPlaying = true
        } else if !queue.isEmpty {
            load(play: true)
        }
        updateNowPlaying()
    }

    func next() {
        guard !queue.isEmpty else { return }
        queue.advance()
        load(play: isPlaying || av.currentItem == nil)
    }

    func previous() {
        // Past the first seconds, or at the first song, Previous starts the song again.
        if position > 3 || queue.position == 0 {
            seek(to: 0)
            return
        }
        queue.back()
        load(play: isPlaying)
    }

    func seek(to seconds: Double) {
        position = seconds
        av.seek(to: CMTime(seconds: seconds, preferredTimescale: 600))
        updateNowPlaying()
    }

    func setShuffle(_ on: Bool) {
        queue.setShuffle(on)
        UserDefaults.standard.set(on, forKey: "shuffle")
    }

    func cycleRepeat() {
        repeatMode = repeatMode.next
        UserDefaults.standard.set(repeatMode.rawValue, forKey: "repeat")
    }

    func jump(upNext offset: Int) {
        queue.jump(upNext: offset)
        load(play: true)
    }

    func remove(upNext offset: Int) { queue.remove(upNext: offset) }

    /// Empties the queue after the current song.
    func clearUpNext() { queue.clearUpNext() }

    /// Stops and removes everything, so the player looks as before anything played.
    /// `undo()` brings it back.
    func clearAll() {
        undoSnapshot = Snapshot(queue: queue, position: position, playing: isPlaying)
        queue.clearAll()
        av.pause()
        av.replaceCurrentItem(with: nil)
        isPlaying = false
        position = 0
        duration = 0
        updateNowPlaying()
    }

    func undo() {
        guard let s = undoSnapshot else { return }
        undoSnapshot = nil
        queue = s.queue
        load(play: s.playing, at: s.position)
    }

    // MARK: loading

    private func activateSession() {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    /// Puts the queue's current song in the player.
    private func load(play: Bool, at seconds: Double = 0) {
        if let obs = endObserver { NotificationCenter.default.removeObserver(obs) }
        endObserver = nil
        statusObserver = nil
        guard let row = currentRow, let url = library.url(for: row), library.isPresent(row) else {
            av.replaceCurrentItem(with: nil)
            isPlaying = false
            updateNowPlaying()
            return
        }
        let item = AVPlayerItem(url: url)
        statusObserver = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            DispatchQueue.main.async {
                guard let self else { return }
                switch item.status {
                case .readyToPlay:
                    // Sound only: switching video tracks off keeps playing in the background.
                    for t in item.tracks where t.assetTrack?.mediaType == .video { t.isEnabled = false }
                    if item.duration.isNumeric { self.duration = item.duration.seconds }
                    self.updateNowPlaying()
                case .failed:
                    self.failed(row)
                default:
                    break
                }
            }
        }
        endObserver = NotificationCenter.default.addObserver(
            forName: AVPlayerItem.didPlayToEndTimeNotification, object: item, queue: .main
        ) { [weak self] _ in self?.ended() }
        av.replaceCurrentItem(with: item)
        position = seconds
        duration = Double(row.track.durationMs) / 1000
        if seconds > 0 { av.seek(to: CMTime(seconds: seconds, preferredTimescale: 600)) }
        if play {
            activateSession()
            av.play()
        }
        isPlaying = play
        updateNowPlaying()
        objectWillChange.send()
    }

    /// The song's format can't play on iPhone (WebM, Opus, MKV…): skip it.
    private func failed(_ row: TrackRow) {
        guard row.id == queue.current else { return }
        notice = "\(row.track.title) can't play on iPhone (\(fileType(row.track.fileName).uppercased()))"
        if queue.upNext.isEmpty && repeatMode == .off {
            av.replaceCurrentItem(with: nil)
            isPlaying = false
        } else {
            queue.advance()
            load(play: true)
        }
    }

    private func ended() {
        switch repeatMode {
        case .one:
            seek(to: 0)
            av.play()
        case .all:
            queue.advance(wrap: true)
            load(play: true)
        case .off:
            if queue.advance(wrap: false) {
                load(play: true)
            } else {
                // Stays on the last song, paused at its start.
                av.pause()
                isPlaying = false
                seek(to: 0)
            }
        }
    }

    // MARK: lock screen and Control Center

    private func setUpRemoteCommands() {
        let c = MPRemoteCommandCenter.shared()
        c.playCommand.addTarget { [weak self] _ in
            guard let self else { return .commandFailed }
            if !self.isPlaying { self.toggle() }
            return .success
        }
        c.pauseCommand.addTarget { [weak self] _ in
            guard let self else { return .commandFailed }
            if self.isPlaying { self.toggle() }
            return .success
        }
        c.togglePlayPauseCommand.addTarget { [weak self] _ in
            self?.toggle()
            return .success
        }
        c.nextTrackCommand.addTarget { [weak self] _ in
            self?.next()
            return .success
        }
        c.previousTrackCommand.addTarget { [weak self] _ in
            self?.previous()
            return .success
        }
        c.changePlaybackPositionCommand.addTarget { [weak self] e in
            guard let e = e as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            self?.seek(to: e.positionTime)
            return .success
        }
    }

    private func updateNowPlaying() {
        let center = MPNowPlayingInfoCenter.default()
        guard let row = currentRow else {
            center.nowPlayingInfo = nil
            return
        }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: row.track.title,
            MPMediaItemPropertyArtist: row.track.artist,
            MPMediaItemPropertyAlbumTitle: row.track.album,
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: position,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0,
        ]
        if let image = Artwork.shared.cached(row.id) {
            info[MPMediaItemPropertyArtwork] = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
        } else {
            Task { [weak self] in
                if await Artwork.shared.image(for: row, library: self?.library) != nil { onMain { self?.updateNowPlaying() } }
            }
        }
        center.nowPlayingInfo = info
    }
}
