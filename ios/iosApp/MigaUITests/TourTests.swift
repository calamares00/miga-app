import XCTest

/// Walks through the app as a person would and keeps a screenshot of each step.
final class TourTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(es)", "-AppleLocale", "es_ES"]
        app.launch()
    }

    func testBooksRecipesAndDetail() {
        let book = element("Cocina del mundo: México")
        XCTAssertTrue(book.waitForExistence(timeout: 60), "The books are not shown")
        pause(3)
        keep("1-books")

        book.tap()
        let recipe = element("Birria de res")
        XCTAssertTrue(recipe.waitForExistence(timeout: 20), "The recipes are not shown")
        pause(3)
        keep("2-recipes")

        recipe.tap()
        XCTAssertTrue(element("Ingredientes").waitForExistence(timeout: 20), "The recipe is not shown")
        pause(3)
        keep("3-recipe")

        for step in 4...7 {
            app.swipeUp(velocity: .slow)
            pause(1)
            keep("\(step)-recipe-scrolled")
        }
    }

    /// A favourite is written to the database and is still there after closing the app.
    func testFavouriteSurvivesARestart() {
        let book = element("Cocina del mundo: México")
        XCTAssertTrue(book.waitForExistence(timeout: 60))
        pause(3) // As in the tour: a tap right after starting can get lost on a busy Mac.
        book.tap()
        let hearts = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Favorita"))
        XCTAssertTrue(hearts.firstMatch.waitForExistence(timeout: 20), "No favourite button")
        hearts.firstMatch.tap()
        pause(2)
        keep("8-favourite")
        app.terminate()
        app.launch()
        XCTAssertTrue(book.waitForExistence(timeout: 60))
        pause(3)
        book.tap()
        XCTAssertTrue(hearts.firstMatch.waitForExistence(timeout: 20))
        pause(2)
        keep("9-favourite-after-restart")
    }

    private func element(_ text: String) -> XCUIElement {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", text))
            .firstMatch
    }

    private func pause(_ seconds: UInt32) { sleep(seconds) }

    private func keep(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
