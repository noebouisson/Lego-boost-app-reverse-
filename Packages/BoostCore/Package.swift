// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "BoostCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "HubLink", targets: ["HubLink"]),
        .library(name: "BlockEngine", targets: ["BlockEngine"]),
        .library(name: "PythonEngine", targets: ["PythonEngine"]),
        .library(name: "AppCore", targets: ["AppCore"]),
    ],
    targets: [
        .target(name: "Localization"),
        .target(name: "HubLink", dependencies: ["Localization"]),
        .target(name: "BlockEngine", dependencies: ["Localization"]),
        .target(name: "PythonEngine", dependencies: ["BlockEngine"]),
        .target(name: "AppCore", dependencies: ["HubLink", "BlockEngine", "PythonEngine"]),
        .testTarget(name: "HubLinkTests", dependencies: ["HubLink"]),
        .testTarget(name: "BlockEngineTests", dependencies: ["BlockEngine"]),
        .testTarget(name: "PythonEngineTests", dependencies: ["Localization", "PythonEngine"]),
        .testTarget(name: "AppCoreTests", dependencies: ["AppCore"]),
    ]
)
