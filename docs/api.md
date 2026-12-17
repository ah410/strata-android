# Strata API as the app uses it

This is the part of Strata's HTTP API the app depends on, written down so you can follow it without
reading the Go code. Strata's routes are registered in `backend/main.go`; the client side is
`data/StrataApi.kt`. If Strata changes one of these, this file and `StrataApi.kt` change with it.

## Rules every request follows

All traffic is HTTPS to one origin. The session is the `__Host-strata` cookie that `POST /api/login`
sets. Sessions live in server memory with a 12 hour idle timeout and a 7 day limit, so a server
restart ends every session.

Every request that isn't a GET carries `X-Strata: 1`, and the app never sends `Origin` or
`Sec-Fetch-Site`, which Strata treats as a cross-site browser request. JSON bodies use
`Content-Type: application/json`. Redirects are never followed.

Status codes the app treats specially:

| Code | Meaning | What the app does |
|---|---|---|
| 401 | not signed in, or wrong passphrase or setup code | goes to sign in, or shows the error on that screen |
| 409 | the file changed since it was read, or setup already done | text and sheet editors offer to reload or save a copy |
| 413 | a reverse proxy rejected an upload chunk | halves the chunk size and retries |
| 421 | the hostname isn't in Strata's allowed hosts | explains how to add it (IP addresses always pass) |
| 428 | first-run setup is pending | shows the setup screen |
| 429 | too many sign-in attempts | waits for `Retry-After` |

Errors come back as `{"error": "..."}` and the text is shown as is.

## Session

| Call | Notes |
|---|---|
| `GET /api/health` | reachability check, no session needed |
| `GET /api/session` | 200 signed in, 401 not, 428 needs setup |
| `POST /api/setup {code, passphrase}` | the code is printed in Strata's logs on first start |
| `POST /api/login {passphrase}` | sets the cookie |
| `POST /api/logout` | |

## Files

| Call | Notes |
|---|---|
| `GET /api/list?path=` | entries of one folder |
| `GET /api/search?path=&q=` | name search below a folder |
| `GET /api/info?path=` | size, dates, item counts |
| `GET /api/state`, `POST /api/favorite {path,on}`, `POST /api/recent {path}` | favorites and recent files |
| `GET /api/thumb?path=&s=256\|512` | JPEG thumbnail of an image or a document's first page |
| `GET /api/raw?path=` | file bytes inline, honours `Range` (video seeking) |
| `GET /api/download?path=` | file bytes as an attachment, honours `Range` (resume) |
| `GET /api/zip?path=&path=` | several paths as one zip stream |
| `GET /api/preview?path=` | office and text files as JSON: `text`, `table`, `doc` or `slides` |
| `POST /api/mkdir {path}`, `/api/move {from,to}`, `/api/copy {from,to}` | |
| `POST /api/delete {path, permanent}` | moves to trash and returns its trash id unless permanent |

## Editors

`GET /api/text?path=` returns the content with a `version`. `POST /api/text {path, version,
content}` saves it and returns the new version, or 409 if the file changed in between.

`GET /api/sheet?path=&sheet=` returns a grid of computed values plus the raw input of each cell.
`POST /api/sheet {path, sheet, version, edits:[{ref, value}]}` applies the edits; a value starting
with `=` is a formula. Strata recalculates and returns the new grid, keeping the file's formulas,
styles and merges.

## Trash and versions

`GET /api/trash`, `POST /api/trash/restore {id}` (returns where it went back to) and
`POST /api/trash/purge {id}` or `{all: true}`. `GET /api/versions?path=`,
`GET /api/versions/download?path=&id=` and `POST /api/versions/restore {path, id}`. Strata keeps
the last 20 versions of a file for up to 90 days.

## Jobs

Long operations start a job and return `{id}`: `POST /api/extract {path}`, `/api/compress {paths,
dir}`, `/api/checksum {path}` and `/api/duplicates {path, minSize}`. Poll `GET /api/jobs/{id}`
for progress and the result, and cancel with `DELETE /api/jobs/{id}`.

## Storage

`GET /api/usage` is the volume's capacity. `GET /api/usage/tree?path=&rescan=` is the size report
for a folder; while Strata is still scanning it says so and the app polls.

## Uploads

Uploads are resumable and use the same protocol as the web interface:

1. `POST /api/uploads {dir, name, size}` returns an id and the chunk size the server prefers.
2. `PUT /api/uploads/{id}` with `Upload-Offset: <n>` and `Content-Type:
   application/offset+octet-stream` sends one chunk. The reply carries the new offset.
3. After a dropped connection, `HEAD /api/uploads/{id}` returns `Upload-Offset` and the upload
   carries on from there.
4. `POST /api/uploads/{id}/finish` moves the file into place and returns its path.
   `DELETE /api/uploads/{id}` throws a partial upload away.

The app sends 8 MB chunks, up to 4 files at a time, and shrinks the chunk after a 413.
