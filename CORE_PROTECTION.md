# Acesso Livre - Core Protection Manifest

The following files and logic blocks are considered **CORE** and should not be modified or removed without extreme caution, as they ensure the stability and accessibility of the launcher.

## 1. Protected Files
- `src/App.tsx`: Core UI logic, state management, and theme synchronization.
- `android/app/src/main/java/com/acessolivre/launcher/MainActivity.java`: Native bridge entry point.
- `android/app/src/main/java/com/acessolivre/launcher/LauncherPlugin.java`: Native app listing logic.
- `android/app/src/main/AndroidManifest.xml`: Permissions and Launcher intent filters.
- `capacitor.config.ts`: App identification.

## 2. Protected Logic Blocks
- **Theme Sync:** The `useEffect` in `App.tsx` that manages `isDarkMode` and `colorScheme`.
- **App Listing:** The `LauncherPlugin.getInstalledApps` method.
- **Dwell Click:** The interval-based logic in `App.tsx` for cursor interaction.
- **Layout Scaling:** The `fontSize: '100%'` and `rem`/`clamp` based styling.

## 3. Developer Instructions
- Do not re-add manual font size controls unless they supplement the system scaling.
- Do not remove `QUERY_ALL_PACKAGES` permission.
- Always ensure `registerPlugin` is called in `MainActivity.java`.
- Maintain Neo-Brutalism contrast ratios (WCAG AAA).

## 4. Safety Fail-safes
- **Error Boundary:** The `main.tsx` now contains a global `ErrorBoundary`. If any new feature crashes the UI, the app will show a friendly "Restart" screen instead of a white screen.
- **State Protection:** In `App.tsx`, always wrap new `localStorage` reads or system queries (like `matchMedia`) in `try-catch` blocks or provide default values.
- **Plugin Safety:** Always check if a Capacitor Plugin exists before calling its methods: `if (Capacitor.Plugins.MyPlugin) { ... }`.
