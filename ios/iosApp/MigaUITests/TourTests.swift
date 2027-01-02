import XCTest

/// Walks through the app as a person would and keeps a screenshot of each step. The recipes are
/// the pack of Mexican cooking, installed from the app's own catalogue.
final class TourTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(es)", "-AppleLocale", "es_ES"]
        app.launch()
    }

    /// The first start: the welcome, the catalogue, a pack and one of its recipes, cooked.
    func test1WelcomePackAndCookingMode() {
        tap("Saltar", timeout: 60)
        keep("01-welcome")
        tap("Explorar packs de recetas")

        // Compose shows its fields as text views.
        let search = app.textViews.firstMatch
        // On a busy Mac the welcome is still sliding to its last page and the tap gets lost.
        if !search.appears(within: 15) && element("Explorar packs de recetas").exists { tap("Explorar packs de recetas") }
        XCTAssertTrue(search.appears(within: 30), "No catalogue")
        waitForCatalogue()
        pause(3)
        keep("02-catalogue")
        search.tap()
        search.typeText("México")
        openThePack("Cocina del mundo: México")
        tap("Instalar")
        // Back in the catalogue once it is installed.
        XCTAssertTrue(app.textViews.firstMatch.appears(within: 120), "The pack was not installed")
        pause(3)
        keep("03-installed")
        tap("Volver")

        tap("Cocina del mundo: México")
        XCTAssertTrue(element("Birria de res").appears(within: 20), "The recipes are not shown")
        pause(3)
        keep("04-recipes")
        tap("Birria de res")
        XCTAssertTrue(element("Ingredientes").appears(within: 20), "The recipe is not shown")
        pause(3)
        keep("05-recipe")
        app.swipeUp(velocity: .slow)
        pause(1)
        keep("06-recipe-scrolled")

        tap("Modo cocina")
        XCTAssertTrue(element("Cerrar modo cocina").appears(within: 20), "No cooking mode")
        tap("Siguiente")
        pause(2)
        keep("07-cooking-mode")

        // "Back" on an iPhone is a swipe from the left edge: first out of the cooking mode, then out of the recipe.
        swipeBack()
        XCTAssertTrue(element("Cerrar modo cocina").waitForNonExistence(timeout: 10), "The swipe does not close the cooking mode")
        XCTAssertTrue(element("Modo cocina").exists, "The swipe closed the recipe too")
        swipeBack()
        XCTAssertTrue(element("Guacamole").appears(within: 10), "The swipe does not go back to the recipes")
        keep("08-back-with-a-swipe")
    }

    /// A favourite is written to the database and is still there after closing the app.
    func test2FavouriteSurvivesARestart() {
        tap("Cocina del mundo: México", timeout: 60)
        // The first recipe of the list.
        XCTAssertTrue(element("Guacamole").appears(within: 20), "The recipes are not shown")
        tap("Favorita")
        pause(2)
        app.terminate()
        app.launch()
        tap("Favoritos", timeout: 60)
        pause(3)
        keep("09-favourites")
        XCTAssertTrue(element("Guacamole").exists, "The favourite was lost")
    }

    /// The other tabs open.
    func test3Tabs() {
        tap("Compra", timeout: 60)
        pause(5)
        keep("10-shopping")
        tap("Buscar")
        pause(2)
        keep("11-search")
        tap("Ajustes")
        pause(2)
        keep("12-settings")
        tap("Apariencia")
        pause(2)
        keep("13-appearance")
    }

    /// The icon on the home screen and the shortcut of a long press on it.
    func test4IconAndItsShortcut() {
        app.terminate()
        let home = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.press(.home)
        let icon = home.icons["Miga"]
        XCTAssertTrue(icon.appears(within: 20), "No icon on the home screen")
        if !icon.isHittable { home.swipeLeft() }
        pause(2)
        keep("14-icon")
        icon.press(forDuration: 1.5)
        // The home screen speaks the language of the phone, not the one the tests give the app.
        let shortcut = home.buttons.matching(NSPredicate(format: "label IN %@", ["New recipe", "Nueva receta"])).firstMatch
        XCTAssertTrue(shortcut.appears(within: 10), "No shortcut:\n\(home.debugDescription)")
        keep("15-shortcut")
        pause(2) // The menu is still opening: a tap now gets lost.
        shortcut.tap()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "The shortcut does not open the app")
        pause(8)
        keep("16-opened-by-the-shortcut")
    }

    /// A recipe as a picture and as a PDF: the app draws them and offers to share or save the file.
    func test5PictureAndPdfOfARecipe() {
        tap("Cocina del mundo: México", timeout: 60)
        tap("Guacamole")
        XCTAssertTrue(element("Ingredientes").appears(within: 20), "The recipe is not shown")
        for (format, file, name) in [("Imagen", "Guacamole.jpg", "17-picture"), ("PDF", "Guacamole.pdf", "18-pdf")] {
            tap("Compartir")
            tap(format)
            XCTAssertTrue(element(file).appears(within: 60), "\(format): no file\n\(app.debugDescription)")
            keep(name)
            tap("Cerrar")
        }
    }

    /// The automatic backup: a folder chosen in Files, and a backup made there at once.
    func test6AutomaticBackup() {
        tap("Ajustes", timeout: 60)
        tap("Copia de seguridad")
        let turnOn = element("Hacer copias automáticas")
        XCTAssertTrue(turnOn.appears(within: 20), "No automatic backup in the settings:\n\(app.debugDescription)")
        if !turnOn.isHittable { app.swipeUp() }
        pause(2)
        turnOn.tap()
        // Files opens to choose the folder: the one it shows will do.
        let open = app.buttons.matching(NSPredicate(format: "label IN %@", ["Abrir", "Open"])).firstMatch
        XCTAssertTrue(open.appears(within: 30), "No folder picker:\n\(app.debugDescription)")
        // It starts in "Recents", where there is nothing to open: the folder is the phone's own, under "Browse".
        let browse = app.buttons.matching(NSPredicate(format: "label IN %@", ["Explorar", "Browse"])).firstMatch
        if browse.appears(within: 5) { browse.tap() }
        pause(2)
        let phone = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label IN %@", ["En mi iPhone", "On My iPhone", "En mi iPad", "On My iPad"])).firstMatch
        if !open.isEnabled && phone.appears(within: 5) { phone.tap() }
        pause(2)
        keep("19-backup-folder")
        XCTAssertTrue(open.isEnabled, "No folder to open:\n\(app.debugDescription)")
        open.tap()
        XCTAssertTrue(element("Cada cuánto").appears(within: 20), "The folder was not kept:\n\(app.debugDescription)")
        pause(2)
        keep("20-backup-settings")
        // The button is at the end of a long screen: what is far below is not there to be found yet.
        let now = element("Hacer copia ahora")
        for _ in 1...4 where !(now.exists && now.isHittable) {
            app.swipeUp()
            pause(1)
        }
        XCTAssertTrue(now.exists, "No button to back up now:\n\(app.debugDescription)")
        pause(2)
        now.tap()
        XCTAssertTrue(element("Última copia").appears(within: 60), "No backup was made:\n\(app.debugDescription)")
        keep("21-automatic-backup")
    }

    /// The first connection of a simulator that has just started may not get through.
    private func waitForCatalogue() {
        for attempt in 1...4 {
            if element("Cocina").appears(within: 30) { return }
            keep("catalogue-attempt-\(attempt)")
            let retry = element("Reintentar")
            if retry.exists { retry.tap() }
        }
        XCTFail("The catalogue does not load:\n\(app.debugDescription)")
    }

    /// The page of a pack reads the catalogue again and gives up after eight seconds, with nothing
    /// to retry on it: on a simulator that has just started (the iPad's) that is not always enough.
    private func openThePack(_ name: String) {
        for attempt in 1...4 {
            tap(name)
            if element("Instalar").appears(within: 20) { return }
            keep("pack-attempt-\(attempt)")
            tap("Volver")
        }
        XCTFail("The page of the pack does not load:\n\(app.debugDescription)")
    }

    private func element(_ text: String) -> XCUIElement {
        app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", text))
            .firstMatch
    }

    private func tap(_ text: String, timeout: TimeInterval = 20) {
        let found = element(text)
        if !found.appears(within: timeout) {
            keep("missing-\(text)")
            XCTFail("\"\(text)\" is not shown:\n\(app.debugDescription)")
        }
        pause(2) // The start screen and the transitions: a tap during one gets lost.
        found.tap()
    }

    private func swipeBack() {
        let edge = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5))
        edge.press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.5)))
        pause(2)
    }

    private func pause(_ seconds: UInt32) { sleep(seconds) }

    private func keep(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}

extension XCUIElement {
    /// On a busy Mac one look at the screen can take longer than the whole wait, which then ends
    /// without having seen what is there: one more look before giving up.
    func appears(within timeout: TimeInterval) -> Bool {
        waitForExistence(timeout: timeout) || exists
    }
}
