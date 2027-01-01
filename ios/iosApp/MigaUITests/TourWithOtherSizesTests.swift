import XCTest

/// The recipes again with the largest letters of the phone's settings and with the screen on its
/// side, to see that nothing is cut off. Runs after TourTests, which installs the pack; on an iPad
/// it shows the wide layout.
final class TourWithOtherSizesTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(es)", "-AppleLocale", "es_ES"]
    }

    override func tearDown() {
        XCUIDevice.shared.orientation = .portrait
    }

    func test1LargestLetters() {
        app.launchArguments += ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityL"]
        app.launch()
        openTheRecipe(keeping: "large-letters")
    }

    func test2OnItsSide() {
        XCUIDevice.shared.orientation = .landscapeLeft
        app.launch()
        openTheRecipe(keeping: "on-its-side")
    }

    private func openTheRecipe(keeping name: String) {
        let pack = element("Cocina del mundo: México")
        XCTAssertTrue(pack.waitForExistence(timeout: 60), "The books are not shown:\n\(app.debugDescription)")
        sleep(3)
        keep("\(name)-1-books")
        pack.tap()
        let recipe = element("Guacamole")
        XCTAssertTrue(recipe.waitForExistence(timeout: 20), "The book does not open:\n\(app.debugDescription)")
        sleep(2)
        keep("\(name)-2-book")
        recipe.tap()
        XCTAssertTrue(element("Ingredientes").waitForExistence(timeout: 20), "The recipe is not shown:\n\(app.debugDescription)")
        sleep(2)
        keep("\(name)-3-recipe")
    }

    private func element(_ text: String) -> XCUIElement {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", text))
            .firstMatch
    }

    private func keep(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
