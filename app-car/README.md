# :app-car

Android Auto: `BrumiCarAppService`, sessions and screens (`CarScreens.kt`, `CarNavigationScreen.kt`, `CarMenuScreens.kt`)
and the themed map surface (`CarMapRenderer.kt`, `CarPanels.kt`). The car follows the same trip as the phone; the phone
app provides it through `PhoneCarBridge` in `:app-phone`. Colours and shapes come from `:core-theme`.
