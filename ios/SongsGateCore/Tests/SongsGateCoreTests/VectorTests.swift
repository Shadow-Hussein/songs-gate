import Foundation
import XCTest
@testable import SongsGateCore

/// Runs the same cases as the Windows and Android apps (docs/test-vectors).
final class VectorTests: XCTestCase {
    private func vectors(_ name: String) throws -> [String: Any] {
        var url = URL(fileURLWithPath: #filePath)
        for _ in 0..<5 { url.deleteLastPathComponent() }
        let data = try Data(contentsOf: url.appendingPathComponent("docs/test-vectors/\(name)"))
        return try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func int64(_ v: Any?) -> Int64 { (v as? NSNumber)?.int64Value ?? 0 }

    func testMerge() throws {
        let v = try vectors("merge.json")
        let cases = try XCTUnwrap(v["cases"] as? [[String: Any]])
        XCTAssertFalse(cases.isEmpty)
        for c in cases {
            let local = c["local"] as? [String: Any]
            let remote = try XCTUnwrap(c["remote"] as? [String: Any])
            let got = Merge.shouldApply(
                localAt: local.map { int64($0["updated_at"]) }, localBy: local?["updated_by"] as? String,
                remoteAt: int64(remote["updated_at"]), remoteBy: remote["updated_by"] as? String ?? ""
            )
            XCTAssertEqual(got, c["apply"] as? Bool, c["name"] as? String ?? "")
        }
        for c in try XCTUnwrap(v["clock"] as? [[String: Any]]) {
            XCTAssertEqual(Merge.stamp(last: int64(c["last"]), now: int64(c["now"])), int64(c["stamp"]), c["name"] as? String ?? "")
        }
    }

    func testSort() throws {
        let v = try vectors("sort.json")
        var tracks: [String: Track] = [:]
        for t in try XCTUnwrap(v["tracks"] as? [[String: Any]]) {
            let id = t["id"] as! String
            tracks[id] = Track(
                id: id, fileName: "", title: t["title"] as! String, artist: t["artist"] as! String,
                album: t["album"] as! String, durationMs: int64(t["duration_ms"]), addedAt: int64(t["added_at"])
            )
        }
        let playlist = try XCTUnwrap(v["playlist"] as? [String])
        for c in try XCTUnwrap(v["cases"] as? [[String: Any]]) {
            let by = try XCTUnwrap(SortBy.parse(c["by"] as! String))
            XCTAssertEqual(PlaylistSort.sort(playlist, tracks: tracks, by: by), c["expect"] as? [String], by.rawValue)
        }
        XCTAssertEqual(PlaylistSort.moved(["a", "b", "c", "d"], from: 0, to: 2), ["b", "c", "a", "d"])
        XCTAssertEqual(PlaylistSort.moved(["a", "b", "c", "d"], from: 3, to: 1), ["a", "d", "b", "c"])
        XCTAssertNil(PlaylistSort.moved(["a"], from: 0, to: 1))
    }

    func testFilter() throws {
        let v = try vectors("filter.json")
        let tracks: [(Track, Bool)] = try XCTUnwrap(v["tracks"] as? [[String: Any]]).map {
            (Track(id: $0["id"] as! String, fileName: $0["file_name"] as! String, title: "",
                   artist: $0["artist"] as! String, album: $0["album"] as! String),
             !($0["missing"] as! Bool))
        }
        func filter(_ o: Any?) throws -> SongFilter {
            let data = try JSONSerialization.data(withJSONObject: o ?? [String: Any]())
            return SongFilter.fromJson(String(decoding: data, as: UTF8.self))
        }
        for c in try XCTUnwrap(v["cases"] as? [[String: Any]]) {
            let f = try filter(c["filter"])
            let label = f.toJson()
            XCTAssertEqual(tracks.filter { f.matches($0.0, present: $0.1) }.map { $0.0.id }, c["shown"] as? [String], label)
            XCTAssertEqual(f.isActive, c["active"] as? Bool, label)
            XCTAssertEqual(SongFilter.fromJson(f.toJson()), f, label)
        }
        for e in try XCTUnwrap(v["file_types"] as? [[String]]) {
            XCTAssertEqual(fileType(e[0]), e[1], e[0])
        }
        let fv = try XCTUnwrap(v["facets"] as? [String: Any])
        let f = try filter(fv["filter"])
        for facet in Facet.allCases {
            let expect = try XCTUnwrap(fv[facet.rawValue] as? [[Any]]).map {
                FacetCount(value: $0[0] as! String, count: ($0[1] as! NSNumber).intValue, checked: $0[2] as! Bool)
            }
            XCTAssertEqual(f.facet(facet, tracks.map { $0.0 }), expect, facet.rawValue)
        }
        XCTAssertEqual(SongFilter.fromJson("not json"), SongFilter())
        XCTAssertEqual(SongFilter(sort: "reverse").sortBy, .title)
    }

    func testYouTubeIdsInFileNames() throws {
        let v = try vectors("youtube.json")
        for e in try XCTUnwrap(v["file_ids"] as? [[String: Any]]) {
            let file = e["file"] as! String
            XCTAssertEqual(Files.youTubeId(file), e["id"] as? String, file)
        }
    }
}

final class QueueTests: XCTestCase {
    func testPlaysInOrderAndWraps() {
        var q = PlayQueue()
        q.start(["a", "b", "c"], at: 1)
        XCTAssertEqual(q.current, "b")
        XCTAssertEqual(q.upNext, ["c"])
        XCTAssertTrue(q.advance(wrap: false))
        XCTAssertFalse(q.advance(wrap: false))
        XCTAssertTrue(q.advance())
        XCTAssertEqual(q.current, "a")
    }

    func testShuffleStartsWithThePickedSong() {
        var q = PlayQueue()
        q.shuffle = true
        q.start(["a", "b", "c", "d"], at: 2)
        XCTAssertEqual(q.current, "c")
        XCTAssertEqual(Set(q.upNext), ["a", "b", "d"])
        q.setShuffle(false)
        XCTAssertEqual(q.current, "c")
        XCTAssertEqual(q.upNext, ["d"])
    }

    func testPlayNextAddToQueueRemoveAndClear() {
        var q = PlayQueue()
        q.start(["a", "b", "c"], at: 0)
        q.enqueue(["x"], next: true)
        q.enqueue(["y"], next: false)
        XCTAssertEqual(q.current, "a")
        XCTAssertEqual(q.upNext, ["x", "b", "c", "y"])
        q.remove(upNext: 1)
        XCTAssertEqual(q.upNext, ["x", "c", "y"])
        q.jump(upNext: 1)
        XCTAssertEqual(q.current, "c")
        q.clearUpNext()
        XCTAssertEqual(q.upNext, [])
        XCTAssertEqual(q.current, "c")
        q.back()
        XCTAssertEqual(q.current, "x")
        q.clearAll()
        XCTAssertNil(q.current)
        q.enqueue(["z"], next: false)
        XCTAssertEqual(q.current, "z")
    }

    func testShuffledEnqueueGoesRightAfterTheCurrentSong() {
        var q = PlayQueue()
        q.shuffle = true
        q.start(["a", "b", "c", "d"], at: 3)
        q.enqueue(["x", "y"], next: true)
        XCTAssertEqual(q.current, "d")
        XCTAssertEqual(Array(q.upNext.prefix(2)), ["x", "y"])
        q.enqueue(["z"], next: false)
        XCTAssertEqual(q.upNext.last, "z")
    }
}

final class DbTests: XCTestCase {
    private func db() throws -> Db {
        let path = FileManager.default.temporaryDirectory.appendingPathComponent("sg-\(UUID().uuidString).db").path
        return try Db(path: path)
    }

    func testLocalChangesAndRemoteMerge() throws {
        let d = try db()
        XCTAssertFalse(d.deviceId.isEmpty)
        XCTAssertTrue(d.addLocalTrack(Track(id: "t1", fileName: "a.m4a", title: "A"), path: "a.m4a"))
        XCTAssertFalse(d.addLocalTrack(Track(id: "t1", fileName: "a.m4a", title: "A"), path: "a.m4a"))
        let p = d.createPlaylist("Mix")
        d.editPlaylist(p.id) { var q = $0; q.trackIds = ["t1"]; return q }
        let (seq, changes) = d.localChanges(since: 0)
        XCTAssertEqual(changes.tracks.map(\.id), ["t1"])
        XCTAssertEqual(changes.playlists.first?.trackIds, ["t1"])
        XCTAssertEqual(d.localChanges(since: seq).1.isEmpty, true)

        // A newer remote tombstone wins, removes the file and isn't pushed back.
        var gone = d.track("t1")!.track
        gone.deleted = true
        gone.updatedAt += 1000
        gone.updatedBy = "hub"
        let applied = d.applyRemote(ChangeSet(tracks: [gone]))
        XCTAssertEqual(applied.count, 1)
        XCTAssertEqual(applied.removedPaths, ["a.m4a"])
        XCTAssertTrue(d.tracks().isEmpty)
        XCTAssertTrue(d.localChanges(since: seq).1.isEmpty)
        // The same record again is a no-op.
        XCTAssertEqual(d.applyRemote(ChangeSet(tracks: [gone])).count, 0)
    }

    func testDeletingATrackTakesItOutOfPlaylists() throws {
        let d = try db()
        d.addLocalTrack(Track(id: "t1", fileName: "a.m4a", title: "A"), path: "a.m4a")
        d.addLocalTrack(Track(id: "t2", fileName: "b.m4a", title: "B"), path: "b.m4a")
        let p = d.createPlaylist("Mix")
        d.editPlaylist(p.id) { var q = $0; q.trackIds = ["t1", "t2"]; return q }
        XCTAssertEqual(d.deleteTrack("t1"), "a.m4a")
        XCTAssertEqual(d.playlist(p.id)?.trackIds, ["t2"])
        XCTAssertEqual(d.tracks().map(\.track.id), ["t2"])
    }

    func testChangeSetWireFormat() throws {
        let json = #"{"tracks":[{"id":"x","file_name":"a.mp3","updated_at":5,"updated_by":"pc"}],"playlists":[]}"#
        let c = try JSONDecoder().decode(ChangeSet.self, from: Data(json.utf8))
        XCTAssertEqual(c.tracks.first?.fileName, "a.mp3")
        let back = try JSONSerialization.jsonObject(with: JSONEncoder().encode(c)) as? [String: Any]
        let t = (back?["tracks"] as? [[String: Any]])?.first
        XCTAssertEqual(t?["file_name"] as? String, "a.mp3")
        XCTAssertEqual(t?["updated_by"] as? String, "pc")
    }
}
