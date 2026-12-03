# FileVault

A multi-user file management system: a Java TCP server that stores each user's files, and a modern
JavaFX desktop client to browse, upload, download, share and recover them.

![Dashboard](FileSystemClientFX/docs/screenshots/dashboard.png)

## Contents

| Folder | What it is |
|---|---|
| [`FileManagementServer`](FileManagementServer) | The server. Plain Java 21, no dependencies. |
| [`FileSystemClientFX`](FileSystemClientFX) | The JavaFX desktop client (Maven). |

Each folder has its own README with more detail.

## Features

- **Accounts:** register and sign in; passwords stored as salted PBKDF2 hashes.
- **Files:** upload (button or drag and drop, including folders), download, rename, move, create folders.
- **Browsing:** breadcrumb navigation, sortable columns, instant search, image preview, built-in video player.
- **Sharing:** share a file with another user; they find it under "Shared with me".
- **Recycle bin:** deleted files and folders can be restored, deleted forever, or the bin emptied.
- **Storage quota:** per-user limit with a usage meter in the sidebar.
- **Administration:** the `admin` account can list users, browse their files and delete accounts.
- **Themes:** dark and light, remembered between sessions.

## Requirements

- JDK 21 or newer
- Nothing else for the server. The client downloads JavaFX through Maven (the included `mvnw` wrapper is enough).

## Quick start

### 1. Start the server

```bash
cd FileManagementServer
javac -d out $(find src -name "*.java")
java -cp out com.filevault.server.ServerMain
```

(In IntelliJ, simply run `com.filevault.server.ServerMain`.)

On the **first start** the server creates an `admin` account with a random password and prints it once
in the console. Copy it. To reset it later, delete the `admin:` line from `users.txt` and restart.

### 2. Start the client

```bash
cd FileSystemClientFX
./mvnw javafx:run          # Windows: mvnw.cmd javafx:run
```

Sign in with the admin account, or click **Create one** to register a user. To connect to a server on
another machine, click **Server settings** on the sign-in screen and enter its host and port.

## Server configuration

| Setting | Environment variable | Default |
|---|---|---|
| Port | `FILEVAULT_PORT` (or first command-line argument) | `5001` |
| Data directory | `FILEVAULT_DATA_DIR` | `./server_files` |
| Per-user quota | `FILEVAULT_QUOTA_MB` | `5120` |

## Keyboard shortcuts (client)

| Key | Action |
|---|---|
| `Enter` | Open the selected item |
| `F2` | Rename |
| `Delete` | Move to the recycle bin (or delete forever when viewing the bin) |
| `Backspace` | Go to the parent folder |
| `Ctrl+F` | Search |
| `F5` | Refresh |

## Project structure

```
FileManagementServer/
  src/com/filevault/server/
    ServerMain.java       entry point, thread pool
    ClientHandler.java    one connection: command handling
    AuthService.java      accounts, password hashing, validation
    FileStorage.java      path sandboxing, listings, recycle bin
    ShareRegistry.java    persisted file shares
    Protocol.java, ServerConfig.java, CommandException.java

FileSystemClientFX/
  src/main/java/com/filevault/client/
    Main, Navigator, Theme, AppPrefs
    NetworkManager        protocol client (one background worker thread)
    LoginController, RegisterController, DashboardController, AdminController
    VideoPlayer, Dialogs, Toasts, Cells
    FileItem, FileTypes, Formats, Icons, PasswordUi
  src/main/resources/com/filevault/client/
    app.css               design system (colour tokens, components, screens)
    icons.css             vector icon set
    *.fxml                views
```

## Data and security notes

- User files live in `server_files/<username>/`; each user's recycle bin is the hidden `.recycle` folder inside it.
- Account and share data are stored in `users.txt` and `shared_files.txt`. **Do not commit these or `server_files/`** (the provided `.gitignore` already excludes them).
- Every path a client sends is checked so it cannot leave that user's own folder.
- Passwords are never logged and never saved by the client; only the username is remembered, and only if "Remember my username" is ticked.
- Plain-text passwords from older versions of the server are upgraded to hashes automatically on startup.

## Customising the client's look

All colours are design tokens at the top of `app.css` (for example `-fv-accent` and `-fv-bg`), defined
once for the dark theme and overridden for the light theme. Changing the brand colour is a one-line edit.
New icons are added as one line in `icons.css`.

In FXML files, separate multiple style classes with **commas**: `styleClass="icon, ic-upload"`.

## Protocol overview

The client and server talk over TCP using `writeUTF` / `readUTF` messages. Arguments are separated by
the control character `\u001F` and list records by `\u001E`, so file names can safely contain any
character. The full command table is in the server's README.

## Troubleshooting

| Problem | Fix |
|---|---|
| "Cannot reach server at localhost:5001" | Start the server first, and check host and port under **Server settings**. |
| "Invalid username or password" | Use the admin password printed on the server's first start, or register a new account. |
| Registration says the password is too short | Passwords need at least 6 characters. |
| A video will not play | JavaFX supports a limited set of codecs (H.264/AAC in MP4 is safest). |
| Class not found or duplicate classes after updating | Delete the old `src/*.java` files in the server and the old `com/example/...` folders in the client. |
