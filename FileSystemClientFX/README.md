# FileVault Client

A modern JavaFX desktop client for the FileVault file-management server: browse, upload,
download, share and recover files from a clean, themeable interface.

| Sign in | Files |
|---|---|
| ![Login](docs/screenshots/login.png) | ![Dashboard](docs/screenshots/dashboard.png) |
| **Preview & details** | **Light theme** |
| ![Preview](docs/screenshots/preview.png) | ![Light](docs/screenshots/light-theme.png) |
| **Recycle bin** | **Administration** |
| ![Recycle bin](docs/screenshots/recycle-bin.png) | ![Admin](docs/screenshots/admin.png) |

## Features

- **Dark and light themes**, switchable at any time and remembered between sessions.
- **Breadcrumb navigation**, sortable columns (folders always stay on top), instant search (`Ctrl+F`).
- **Details panel** with file info and live **image preview**; built-in **video player**.
- **Upload** via button or **drag & drop** (files *and* whole folders); multi-file **download**.
- **Move** with a folder picker, **rename**, **share** with another user, bulk actions.
- **Recycle bin** that really holds deleted files *and folders*: restore, delete forever, empty bin.
- **Storage meter** driven by the server-side quota.
- Right-click **context menus**, toast notifications, transfer progress, connection status.
- The UI never freezes: every network call runs on a background thread.

### Keyboard shortcuts

| Key | Action | Key | Action |
|---|---|---|---|
| `Enter` | Open selected item | `F2` | Rename |
| `Delete` | Move to bin / delete forever | `Backspace` | Parent folder |
| `Ctrl+F` | Search | `F5` | Refresh |

## Run it

Requires **JDK 21+**. Start the server first (see `FileManagementServer`), then:

```bash
./mvnw javafx:run        # Windows: mvnw.cmd javafx:run
```

On the sign-in screen, **Server settings** lets you point the client at another host/port.

## Project layout

```
src/main/java/com/filevault/client
  Main, Navigator            application entry and screen switching
  Theme, AppPrefs            dark/light palette, remembered settings (no passwords!)
  NetworkManager             protocol client; single background worker thread
  LoginController, RegisterController, DashboardController, AdminController
  VideoPlayer                media player + controls
  Dialogs, Toasts, Cells     reusable UI building blocks
  FileItem, FileTypes, Formats, Icons, PasswordUi   models and helpers
src/main/resources/com/filevault/client
  app.css                    design system: tokens, components, screens
  icons.css                  vector icon set (CSS shapes: `<Region styleClass="icon, ic-upload"/>`)
  *.fxml                     views
```

## Customising the look

All colours are *design tokens* at the top of `app.css` (`-fv-bg`, `-fv-accent`, …), defined once
for the dark theme (`.root`) and overridden for light (`.root-light`). Changing the brand colour is a
one-line edit of `-fv-accent`. Add an icon by adding one `.ic-name { -fx-shape: "…" }` line to `icons.css`.

> In FXML, separate multiple style classes with **commas**: `styleClass="icon, ic-upload"`.
