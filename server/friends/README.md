# Nova Friends service

The game sends JSON POST requests to `/api/nova-friends/v1/`. nginx terminates HTTPS, applies a per-IP request limit and proxies to the two loopback addresses in `location.conf`: port 18473 for the requests and port 18474 for the way into the world of a friend, which is a WebSocket at `/api/nova-friends/v1/world`. Declare `limit_req_zone $binary_remote_addr zone=nova_friends:4m rate=8r/s;` at HTTP scope before including the location in the TLS server.

The systemd unit runs one threaded Gunicorn worker. Pending OAuth flows live in that worker for a few minutes. Restarting it cancels pending logins. Where friends play, their visits and the open ways between two games also live only in that worker, so it has to stay the only one. Profiles and sessions live in SQLite in the systemd state directory. For a live backup use SQLite's backup API so committed WAL pages are included. Restrict access to backups as carefully as the database.

Install the Python dependencies in `/opt/nova-friends/venv`, put `app.py`, `lobby.py`, `capes.py` and `worlds.py` in `/opt/nova-friends` and install `nova-friends.service` under `/etc/systemd/system`. Supply `GOOGLE_ID`, `GOOGLE_SECRET` and `MICROSOFT_ID` in the root-only file `/etc/nova-friends/oauth.env`. Use a Google desktop client with loopback redirect and a Microsoft consumer application with public device flow enabled. Keep this file outside the repository. Keep access logs free of credentials, messages and sign-in codes.

## Sessions and the lobby

- A session lasts 180 days from its last use, and an account keeps its ten newest ones.
- `lobby.py` knows where a friend plays (`place`, `lobby`) and carries the question of a guest to the host (`knock`, `visit`, `reply`, `leave`). Only friends see a place, and only while **Share game** is on. A place also holds what the player wears, one line of numbers from `Outfit.java`. `ping` and `sync` return a mark of what all friends in a world wear (`worn`), and `looks` returns the lines themselves. `peek` returns a place without a visit.
- Whoever asks for the `lobby` of a friend stands in it, up to six players together. `full` says that there was no room. `sync` returns a mark of the others in the own lobby (`party`), `crew` returns them, and `out` leaves. Friends of friends see the nickname, the skin and the cosmetics of each other there, never where somebody plays. Invisible and blocked players are left out.
- The host chooses the background of a lobby. `place` tells it as a number (`scene`), and the operation `scene` changes it at once. The answer to `lobby` returns the one of the host with `own`, which is true for the host. The host is whoever is visited and visits nobody; when players visit each other, it is the one who was visited first.
- `call` asks a friend into the own lobby, `uncall` takes it back, and `answer` accepts or declines. `ping` and `sync` bring the invitations that wait (`calls`), how the own ones stand (`called`), and the longest picture that a place may have (`picture`).
- `worlds.py` joins the two connections of an approved visit. Both sides show a ticket, which is valid for a short time and then as long as the visit lasts. It passes the bytes of the game on and stores nothing on the disk. Every second it sends a ping to both sides, so that no network takes the connection for a dead one. A game that speaks `nova.2` calls again when its connection is lost, and both sides repeat what has not arrived; the service waits 45 seconds for it. Older games keep one connection for the whole visit.
- `capes.py` keeps the pictures that players put on their capes, in `capes` of the state directory. `cape` gives a picture to the own profile: first only its name, and the file itself (up to 480 KB) when the answer says that it is not there yet. `art` returns a file. A player keeps the three newest pictures and may send 30 an hour. Only signed-in players send and read them. The service never opens a picture and nobody checks what it shows, so a picture that must go is deleted by hand, both the file and its rows in the table `capes`.
- `looks` with a `room` and the names of the players around (`near`) also returns the capes of strangers on the same server. A room is a mark of the address of the server, never the address itself. The names of the players come from their games and are not verified.
- With markers enabled, clients include a server-and-dimension room ID in authenticated ping and sync requests. A signal lasts 30 seconds and replaces the sender's previous one. Only accepted friends see it unless the sender chooses all Nova users. Both directions of blocking and invisible senders are filtered. Room IDs are client supplied and do not prove server membership. A player signal carries the target UUID, nickname and initial coordinates. Each viewer updates its position locally while the target is visible.
- An older game works with this version of the service, and a newer game with an older service hides what it does not offer.

To update, replace the four files and `location.conf`, then restart `nova-friends` and reload nginx. The limit for the size of a request is in `location.conf` and in `app.py`. The database gets its new columns by itself.

## Shared visual configs

Deploy the updated `app.py` and restart the single worker. Startup adds the `configs` table and indexes to the existing database. No changes to the proxy or OAuth configuration are needed. Older servers do not return a code, so the client leaves the conversation untouched.

Signed-in profiles can call `publish_config` with a name and a flat map of string values in `config`. The service stores an immutable snapshot of up to 64 KiB and returns 16 hex digits. Publishing the same name and payload again refreshes its 90-day lifetime. Each owner may have 100 unexpired codes. The next upload removes expired rows.

Any signed-in profile holding the code can use `config` with `code` to retrieve that snapshot. Keep codes and payloads out of logs. Sharing in a conversation uses the existing friend check and ordinary message history. Clients fetch the payload only on **Add**, validate the visual keys locally and require **Apply** separately.

For the isolated integration check, compile `tools/ConfigShareTest.java` against the mod and game classpath. Run `python server/friends/test_configs.py java -ea -Djava.awt.headless=true -cp "<mod, game and test classpath>"` from the repository root with the service dependencies installed. This uses a temporary database, two disposable profiles and a loopback HTTP server.

## Checks

Run `venv/bin/python test_friends.py` and `venv/bin/python test_worlds.py`, each as a separate process. They use a temporary state directory and local ports. `tools/FriendsCheck.java` tests the search and the local callback of the sign-in with assertions enabled. Passing `live` also checks the HTTPS endpoint and starts provider handshakes without completing a login. To point a game at another service, start it with `-Dnova.friends.api=http://127.0.0.1:8795/`.
### Graffiti

Restart the updated friends service with its existing database. Startup creates the sprays table and indexes. Updated clients send an optional sprayRoom on ping/sync, independently of shared markers. A spray contains integer block x/y/z, face (down, up, north, south, west, east) and a built-in art ID (0–5). No image uploads. One current spray per account, 5 s cooldown, visible for 30 s. Expired rows are removed on the next graffiti request. Logout removes the spray.

Sharing is opt-in. Coordinates and the Nova profile name are visible to other users requesting the same server and dimension, including non-friends. Room hashes are self-reported and cannot verify membership or distinguish instances behind one proxy. Blocks and invisible status filter results. A legacy service ignores these fields and the client falls back to local painting.
