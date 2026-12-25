# Nova Friends service

The game sends JSON POST requests to `/api/nova-friends/v1/`. nginx terminates HTTPS, applies a per-IP request limit and proxies to the two loopback addresses in `location.conf`: port 18473 for the requests and port 18474 for the way into the world of a friend, which is a WebSocket at `/api/nova-friends/v1/world`. Declare `limit_req_zone $binary_remote_addr zone=nova_friends:4m rate=8r/s;` at HTTP scope before including the location in the TLS server.

The systemd unit runs one threaded Gunicorn worker. Pending OAuth flows live in that worker for a few minutes. Restarting it cancels pending logins. Where friends play, their visits and the open ways between two games also live only in that worker, so it has to stay the only one. Profiles and sessions live in SQLite in the systemd state directory. For a live backup use SQLite's backup API so committed WAL pages are included. Restrict access to backups as carefully as the database.

Install the Python dependencies in `/opt/nova-friends/venv`, put `app.py`, `lobby.py` and `worlds.py` in `/opt/nova-friends` and install `nova-friends.service` under `/etc/systemd/system`. Supply `GOOGLE_ID`, `GOOGLE_SECRET` and `MICROSOFT_ID` in the root-only file `/etc/nova-friends/oauth.env`. Use a Google desktop client with loopback redirect and a Microsoft consumer application with public device flow enabled. Keep this file outside the repository. Keep access logs free of credentials, messages and sign-in codes.

## Sessions and the lobby

- A session lasts 180 days from its last use, and an account keeps its ten newest ones.
- `lobby.py` knows where a friend plays (`place`, `lobby`) and carries the question of a guest to the host (`knock`, `visit`, `reply`, `leave`). Only friends see a place, and only while **Share game** is on.
- `worlds.py` joins the two connections of an approved visit. Both sides show a ticket, which is valid for a short time and then as long as the visit lasts. It passes the bytes of the game on and stores nothing on the disk. Every second it sends a ping to both sides, so that no network takes the connection for a dead one. A game that speaks `nova.2` calls again when its connection is lost, and both sides repeat what has not arrived; the service waits 45 seconds for it. Older games keep one connection for the whole visit.
- An older game works with this version of the service, and a newer game with an older service hides what it does not offer.

To update, replace the three files and `location.conf`, then restart `nova-friends` and reload nginx. The database gets its new columns by itself.

## Checks

Run `venv/bin/python test_friends.py` and `venv/bin/python test_worlds.py`, each as a separate process. They use a temporary state directory and local ports. `tools/FriendsCheck.java` tests the search and the local callback of the sign-in with assertions enabled. Passing `live` also checks the HTTPS endpoint and starts provider handshakes without completing a login. To point a game at another service, start it with `-Dnova.friends.api=http://127.0.0.1:8795/`.