# FileVault Server

Multi-user TCP file server used by the FileVault client. Plain Java, no dependencies.

## Run

```bash
javac -d out $(find src -name "*.java")          # Windows PowerShell: see IDE note below
java -cp out com.filevault.server.ServerMain [port]
```

In IntelliJ: run `com.filevault.server.ServerMain`.

On the **first start** an `admin` account is created with a random password that is printed once in
the console. To reset it, delete the `admin:` line from `users.txt` and restart.

### Configuration

| Setting | Env variable | Default |
|---|---|---|
| Port | `FILEVAULT_PORT` (or first argument) | `5001` |
| Data directory | `FILEVAULT_DATA_DIR` | `./server_files` |
| Per-user quota | `FILEVAULT_QUOTA_MB` | `5120` |

## Security

- Passwords are stored as **salted PBKDF2-HMAC-SHA256** hashes; plain-text entries from older
  versions are upgraded automatically on startup. Passwords are never logged.
- Every client path is resolved and verified to stay inside the user's own folder
  (no `../`, absolute paths, or sibling-prefix tricks); the recycle bin is not addressable as a normal path.
- Usernames are validated, and compared case-insensitively on registration so two accounts can
  never share a folder on Windows/macOS.
- Five failed logins on one connection end the connection; failures are slowed down.
- Uploads are written to a temp file and moved into place only when complete; quota enforced.
- Sharing is checked against the share registry on every download.

## Data layout

```
server_files/<user>/...            the user's files
server_files/<user>/.recycle/      recycle bin  (<epoch-millis>##<url-encoded original path>)
users.txt                          username:pbkdf2$iterations$salt$hash
shared_files.txt                   owner|target|path|filename
```

## Protocol

Requests/replies are `writeUTF`/`readUTF` strings. Arguments of one command are separated by
`US` (`\u001F`), list records by `RS` (`\u001E`) — so file names may contain any character.

| Command | Reply |
|---|---|
| `LOGIN user US pass`, `REGISTER user US pass` | `OK` / `ERROR msg` |
| `LISTDIR path` | records `D\|F US name US size US modifiedMillis` |
| `LISTFOLDERS` | folder paths (all levels) |
| `MKDIR path` · `DELETE path` (→ recycle bin) · `RENAME old US new` · `MOVE path US destFolder` | `OK` / `ERROR` |
| `UPLOAD path US size` + *size raw bytes* | `OK` / `ERROR` |
| `DOWNLOAD path` | `OK size` + *size raw bytes* / `ERROR` |
| `USAGE` | `OK used quota` |
| `LISTBIN` | `B US id US originalPath US isDir US size US modified` |
| `RESTORE id` · `PERMANENTDELETE id` · `EMPTYBIN` | `OK` / `ERROR` |
| `SHARE user US path` · `UNSHARE user US path` | `OK` / `ERROR` |
| `LISTSHARED` | `S US owner US path US name US size US modified` |
| `DOWNLOADSHARED owner US path` | like `DOWNLOAD` |
| `LISTUSERS` · `VIEWUSERFILES user US path` · `DELETEUSER user` *(admin only)* | records / `OK` |

## Source layout

```
src/com/filevault/server
  ServerMain       bootstrap, thread pool
  ClientHandler    one connection: command dispatch
  AuthService      accounts, hashing, validation
  FileStorage      path sandbox, listings, recycle bin
  ShareRegistry    persisted shares
  Protocol / ServerConfig / CommandException
```
