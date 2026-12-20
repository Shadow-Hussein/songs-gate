// swift-tools-version:5.9
import PackageDescription

// The iPhone app's logic that needs no UI: models, merge and clock, sorting, filters, the play
// queue, the database and the sync client. `swift test` runs the shared docs/test-vectors.
let package = Package(
    name: "SongsGateCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "SongsGateCore", targets: ["SongsGateCore"])],
    targets: [
        .target(name: "SongsGateCore"),
        .testTarget(name: "SongsGateCoreTests", dependencies: ["SongsGateCore"]),
    ]
)
