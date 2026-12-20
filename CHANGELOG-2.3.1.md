# DashLink 2.3.1

## Visual corrections
- Reworked first-run setup into a DashLink dashboard-style onboarding screen with clear progress and a focused connection checklist.
- Replaced the launcher artwork with a geometric connected-car and wireless mark, including adaptive and monochrome variants.

## Connection behaviour
- Preserves the proven Haima 8S / CarbitLink USB and wireless transport implementation.
- Quick Connect checks USB accessory first and uses wireless discovery when no supported car accessory is attached.
- Android Auto's head-unit server still requires user activation through Android Auto settings when it is stopped.

## Verification
- Build and unit tests must pass before distributing the APK.
- Verify the packaged launcher icon and onboarding resources in the generated APK before calling the visual corrections complete.
