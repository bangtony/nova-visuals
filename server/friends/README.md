# Nova Friends service

The game sends JSON POST requests to `/api/nova-friends/v1/`. nginx terminates HTTPS, applies a per-IP request limit and proxies to the loopback address in `location.conf`. Declare `limit_req_zone $binary_remote_addr zone=nova_friends:4m rate=8r/s;` at HTTP scope before including the location in the TLS server.

The systemd unit runs one threaded Gunicorn worker. Pending OAuth flows live in that worker for a few minutes. Restarting it cancels pending logins. Profiles and sessions live in SQLite in the systemd state directory. For a live backup use SQLite's backup API so committed WAL pages are included. Restrict access to backups as carefully as the database.

Install the Python dependencies in `/opt/nova-friends/venv`, put `app.py` in `/opt/nova-friends` and install `nova-friends.service` under `/etc/systemd/system`. Supply `GOOGLE_ID`, `GOOGLE_SECRET` and `MICROSOFT_ID` in the root-only file `/etc/nova-friends/oauth.env`. Use a Google desktop client with loopback redirect and a Microsoft consumer application with public device flow enabled. Keep this file outside the repository. Keep access logs free of credentials, messages and sign-in codes.

Run `venv/bin/python test_friends.py` as a separate process. It uses a temporary state directory. The game-side checks in `tools/FriendsCheck.java` render both themes and test the local callback with assertions enabled. Passing `live` also checks the HTTPS endpoint and starts provider handshakes without completing a login.
