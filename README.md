# Road (phone) - formerly YTM test

**1.16.0**: Video → Serverul Jellyfin: the address, user and password of a Jellyfin server, set on the phone at any time.
They go to the car on every connection (`{"jellyfin":{server,user,password}}`, never in the log); Road 0.6.6 logs in
with them when they changed.

**1.15.0**: the car's Rhythm through the microphone where Android gives the app only silence for what the phone plays
(Samsung, Android 17): the car's speakers heard in the cabin, only the bass's energy computed and thrown away, nothing
recorded or sent but the beats. Android shows the microphone dot while it is on; it needs Road opened on the phone
since the phone started (as the dictation).

**1.14.1**: the beats found on any phone's level (relative only, the capture normalized, not by the volume); every 3 s
what it hears (frames, silent ones, the bass's top) to the car's Rhythm tab. A song tapped in a list is watched 8 s:
when YouTube Music starts it and then goes to another (the list's first), it is started alone.

**1.14.0**: the music's beats for the car's ambient lights (Road 0.6.1, Lights - Rhythm): while the car asks, Android's
Visualizer on what the phone plays (the microphone permission Road already has; nothing recorded or sent but the beat
and its strength), the bass's jumps sent as beats; off 25 s after the car stops asking, and when it goes.

**1.13.1**: a song tapped in a playlist in the car (Noi, Leila) no longer starts the list's first song: when YouTube
Music's copy of the list is older (a song just added), the song starts from a new list of YouTube's own made from the
list's songs from it on; and another song of the list is never taken for the tapped one under another name.

**1.13.0**: the song's place and length go to the car (Road 0.5.4's progress bar), and the car can move it (a
finger on the bar, the iDrive knob: 10 s a detent).

**1.12.0**: the car learns which songs are already in Noi and Leila (the phone reads both lists every 15 minutes while
the car is connected, and each time one is opened): every song sent to the car (the queue, the open list, the search,
the one playing) says the lists it is in. Road 0.4.9 shows "Noi", "Leila" or "Noi + Leila" in place of its +.

**1.11.0**: "Reîmprospătează Top 40" (Altele): Top 40 read again now from Kiss FM, ProFM and Radio ZU (it is read again
by itself after 6 hours). The row says when it was read, how many songs each station gave (0: its page could not be
read, the chart made from the others) and how many were found on YouTube.

**1.10.0**: the weather where the phone is, for Road 0.4.5: Open-Meteo (free, no key), at most every 15 minutes while
the car is linked, the place rounded to about 1 km and never logged. Sent to the car: °C, the sky, the rain or snow due,
and the next 4 hours (°C, the sky, the chance of rain).

**1.9.0**: "Pornire automată" (Altele): Google Maps stopped at the route's preview for every route the car asked, however
it was asked. Road's accessibility service (turned on in Settings, Accessibility, Road) presses its Start: only in Google
Maps and only for 30 s after the car asked a route or a stop. Its log line says "Start apasat", or the ids of Maps'
buttons it saw (never their texts). Installed from outside a store, Android may grey it out: App info, ⋮, Allow
restricted settings. Built with resources now (res/, compiled by Debian's aapt in build-linux.sh).

**1.8.4**: Maps opened without the route (unlocked and locked): the map was started from Go's onCreate, before Go was on
the screen, and Android 15+ may then only bring Maps to the front without its intent. Now Go starts it once its window
is focused (1.5 s at most), with the background start allowed in its options.

**1.8.3**: a route from the car: Maps is given 15 s to navigate (locked, with Android Auto, it can take over 10 s) and
the third ask (Maps started afresh) only with the phone unlocked: locked, it could cut short a start on its way. A stop
asked within 1 km of the destination: the places around the phone, said so (no longer "no destination").

**1.8.2**: "Verifică cheia" (Altele, Opriri pe drum): one small ask to Google Places and one to the Routes API with the key,
each "OK" or Google's reason in plain words (the API not enabled, the key restricted, no billing, a wrong key). The key
stays on the phone; the log says only ok or not.

**1.8.1**: a route from the car's place buttons: with the phone unlocked, Google Maps stayed at the route's preview (its
Start), locked it navigated. Now Road checks that Maps navigates (its notification with an Exit button) and, if not, asks
once more with Maps' task started afresh; the log says how it went ("navigatia confirmata", or Maps' notification buttons).
The rest of a start no longer keeps the car's next command waiting.

**1.8.0**: a stop on the way (Road 0.4.3) is looked for along the route to the destination the car started: the route
from Google's Routes API (the same key: turn on "Routes API" for it), then the kind or the name along it (Places' Text
Search along a route), each place with its detour (the drive here -> it -> the destination, less the route's own) and the
drive to it; the ones on the way first. Without a destination, or without the Routes API, the places near the phone, as
before, with a note on the car.

**1.7.4**: the place buttons' route stopped at Google Maps' preview (its Start on the phone): now the Maps link sets the
destination, then 1.5 s later `google.navigation:` on the same place starts the navigation; the notification's tap
starts it too. Waze as before. Not tried in the car yet.

**1.7.3** (Road 0.4.2): another destination typed in the car: the same Google Places search (Text Search), wider
(50 km), in Google's own order, each place with its short address; the one picked starts as the place buttons' routes.
Not tried in the car yet.

**1.7.2** (Road 0.4.1): the car knows when a route is on in Google Maps or Waze (their navigation notification, read
with the notification access the family's messages already have) and its X ends it with the notification's own Exit
button; the destination kept for the stops is forgotten. Not tried in the car yet.

**1.7.1**: the place buttons' route opened Google Maps without starting it (Android Auto on): the route now goes as
a Maps URL with `dir_action=navigate` (as the stops already did), in place of `google.navigation:`. Not tried in the car yet.

**1.7.0** (Road 0.4.0, a stop on the way): the car asks for places near the phone (fuel, food, coffee, pharmacy,
parking, or a typed name) and the phone looks them up in Google Places (the new API: Nearby Search, Text Search),
with your own key: Altele -> Opriri pe drum (a Google Cloud project with "Places API (New)" on and billing; the key
stays on the phone, sent only in a header to places.googleapis.com). The ones ahead first, at most 6, with the
distance; closed places left out. The one picked opens in Google Maps as a stop on the way to the destination the
car's button set last (12 h), or alone if there is none. Asks for the location (and "always", so it works with the
phone in the pocket). Only counts go to the log, never the places nor the key. Waze takes no stops. Not tried in the
car yet.

**1.6.2** (Road's place buttons): the phone locked no longer stops the route. `Go` shows over the lock screen and
starts Google Maps (or Waze) there; the route goes on to the car (Android Auto) without unlocking the phone. The
notification stays, in case the map still waits for the unlock. Not tried in the car yet.

**1.6.1** (Road 0.3.8): a song tapped in the search's results, or in a list YouTube gives no id for, starts with the
songs after it as a list of YouTube's own (`watch_videos`, as Top 40's), so the next one follows it instead of YouTube
Music's own pick. Not tried in the car yet.

**1.0** (14.12.2026): the phone's app for the BMW apps (Road, Muzica pasager), cleaned up. The test buttons (A-K, 1-5),
the 0.4 HTTP server (8765) and the phone dialling the car are gone; what the car uses stays, moved into a foreground
service (`Car.java`) that runs with the screen off. The screen (`Main.java`): the car's state, the link switch, what
needs allowing (notification access, microphone, notifications), dictation for Claude, the SSH tunnel, the two
playlists and the family's names, the forgotten cars, the log under Details. New:
- dictation: the car sends `{"cmd":"listen","id"}`, the phone answers `{"heard":{"id","st","text"?,"err"?}}`
  (`listening`, `partial`, `final`, `err`); the text is never logged. hello carries `"caps":["listen"]`.
- the SSH tunnel (off by default): port 2222 on the phone's Tailscale address only, from tailnet addresses only, to the
  car's port 22 (its address on the hotspot, else 172.16.222.97). From a PC on the tailnet:
  `ssh -p 2222 -i ~/.ssh/x5_mgu root@<the phone's Tailscale IP>`. Not tried in the car yet.

**1.6.0**: in place of the tops, YouTube Music's lists of new music (Noutati, Hituri, Dance, Rock), Top 40 (Kiss FM,
ProFM and Radio ZU's charts in one), and Radio: songs like the one that plays. Noi and Leila stay.

**1.5.1**: the video id of the song that plays found by its title and artist (YouTube Music does not say it): the car's +
button (add to a playlist) needs it.

**1.5.0**: two more lists for the car, YouTube's Top 100 Music Videos for Romania and Global (the first 50 of each).

**1.4.0**: a song tapped in the car is found by its key, not only by its place in the list (the list moves meanwhile);
far in the queue the song itself is started; what plays is checked, a paused player played, and the car told when it did
not start. The commands `jump`, `plplay` and `resplay` take `key`; `done` comes once it is known.

**1.3.1**: a route from the car opens through an empty activity (`Go`), so Road knows when Android refused it; the
notification to tap is always there; "Încearcă traseul" in Altele tries it without the car.

**1.3.0**: the car's place buttons (Road 0.3.2): `{"cmd":"nav","lat","lon","name","app"}` starts Google Maps or Waze with
the route. Needs "Display over other apps"; without it, or with the phone locked, a notification to tap. The car's lamp button: `{"cmd":"light","on"}` turns one Shelly switch on or off through Shelly
Cloud (`Light.java`; the server, the key and the device are typed on the phone and stay there), its state in `state.light`.

**1.2.0**: a message for Claude written or spoken on the phone (Claude page: Vorbește / Scrie), shown in the car's
message bar and sent from there (needs Road 0.3.1). The field the car asks for can be spoken too, not only typed.

**1.1.0**: a simpler screen (`Main.java`, its parts in `Ui.java`). Home: the car (with the song and its cover), what
needs allowing (one at a time, only when missing), and six sections opened with a tap; no field is on show, they come
up in a bottom sheet. New:
- a playlist shared from YouTube Music to Road is set as Noi or Leila; or its copied link is pasted;
- the Claude relay from a QR code on the PC (Road's `tools/claude-start.cmd`): `road://claude?s=<address>&t=<token>`,
  opened by the camera, shared to Road or pasted (`Link.java`); asked first. With no car linked the token waits in the
  app's private settings; sent to the car, it is deleted from the phone. Never logged;
- the family's names picked from the contacts (no contacts permission: only the one picked is read);
- buttons for the hotspot's settings, YouTube, YouTube Music, Tailscale.
The protocol with the car is the same as 1.0.3's. Not tried on a phone or in the car yet.

**1.0.3** (Road 0.2.0): Share from YouTube (or any app, a YouTube link): pick Road in the share sheet and the video
plays in the car's Road (Video + music): `{"share":{"yt":"<11-char id>"}}` (`Share.java`; the link's title is not
sent or logged). The car's state now has the song's video id (`now.id`, from YouTube Music's media id) and the
playlists' ids (`lists[].id`): Road's + on the Music page adds the song to Noi or Leila with the car's YouTube
account. Not tried in the car yet.

**1.0.2**: the phone as the car's keyboard (Road 0.1.11). When Road needs text (a search, a source, Jellyfin, IPTV, the
AntenaPlay account, a message for Claude) and the phone is linked, the car sends `{"cmd":"ask","id","title","mask"}`;
a notification "Masina cere: <title>" pops up: write in it (Enter sends), or tap it for a big field (`Type.java`).
A password (`mask`) is never offered in the notification's own field, only in the screen, masked. The answer:
`{"typed":{"id","text"}}` or `{"typed":{"id","cancel":true}}`; `{"cmd":"ask_end","id"}` = the car took the field back
(the same button pressed again in the car opens the iDrive keyboard). Nothing typed is kept or logged. hello's caps:
`["listen","type"]`. Not tried in the car yet.

The history below is the test app's.

# YTM test

A tiny Android test app: can a third-party app browse, search and play YouTube Music through its
media service, the way Android Auto does? Every step is written to an on-screen log ("Copiaza log" copies it).

Built without Gradle: aapt2 + javac + d8 + apksigner (see build.sh). The two classes under `android/support/` only
mirror the parcel format of androidx's MediaItem and ResultReceiver, for the search results.

## Tests

- **0.1** (buttons 1-5): MediaBrowser connection, browse, search, play. YouTube Music refuses unknown apps.
- **0.2** (buttons A-D): its media session through notification access: now playing, play / pause / next,
  `playFromSearch`, a `music.youtube.com/watch?v=` link, `playFromUri`. Works.
- **0.3** (buttons E-G, "Sari la #N"): where an "Up next" list can come from.
  - **E Coada**: the queue YouTube Music publishes on its media session (`getQueue`), and `skipToQueueItem`.
  - **F Playlist**: a playlist's songs, through the official YouTube Data API when a key is given, else through
    YouTube Music's internal interface; a song is started with `playFromUri` (`watch?v=ID&list=PL...`).
  - **G Sugestii**: YouTube Music's own suggestions (its radio) for the current song, through its internal
    interface (unofficial, read only); a song is started with `playFromUri` (`watch?v=ID&list=RDAMVM...`).
  0.3.3 result: YouTube Music publishes its real Up next queue (25 songs) but not skipToQueueItem; the internal suggestions work too.
- **0.3.4**: "Sari la #N" on the queue = "next" N-1 times (keeps the queue); "H #N id" starts a queue item with playFromMediaId; the queue items' media ids are logged.
  Result: "next" x N reaches the song and keeps the queue (about 0.6 s a step). Queue items carry no media id, uri or
  extras, so H cannot work, and there is no "previous" action: only songs after the current one can be reached this way.
  F without a key read a 34-song playlist; `watch?v=ID&list=PL...` started song #4 with the playlist as the queue.
- **0.4** (test 0d, "Server masina"): a small HTTP server on port 8765 for the car's app (`av_muzica` in the private
  x5-termene repo). Local network only, no password (a test): `GET /ping`, `/state` (now playing, the queue and the active
  index), `/cmd?do=pause|play|next` and `/cmd?do=jump&n=<queue index>` ("next" until there, songs after the current one only).
  The car asks, the phone answers: the head unit's firewall does not let the phone open a connection to it.
  Result in the car: the car's apps have no network at all (`ENETUNREACH` / timeouts, no DNS), so this server is unused.
- **0.5** ("Conectare masina"): the phone connects to the car's service `av-muzica-d` (port 8766 on the car's Wi-Fi,
  opened in the unit's firewall by the service, as RideTube's phone remote does). JSON lines: the phone sends `hello`,
  then its state (as `/state`) when it changes and at least every 4 s; the car sends `{"cmd", "n", "id"}` and gets
  `{"done": {"id", "ok", "err"}}`. The car's address: the one typed in, else the Wi-Fi gateway, else 172.16.222.97.
  0.5.1: the socket is bound to the Wi-Fi network (`Network.bindSocket`): the car's Wi-Fi has no internet, so Android
  sent the connection over mobile data (0.5 in the car: "from 10.137.x.x", timeouts).
  0.5.2: bound to the car's Wi-Fi it got `ENETUNREACH`: that network belongs to Android Auto. The head unit is also a
  client of the phone's hotspot (its internet), so the phone now looks for port 8766 there too: the IP typed in, the
  last one found, the car's Wi-Fi gateway, then every address of the phone's other local networks (/24, 64 at a time).
- **0.6**: typed in (10.85.60.211, the head unit on the hotspot) it still timed out: the car's input firewall drops
  new connections before the service's rule. So the car calls the phone: with "Conectare masina" on, the phone also
  listens on 8766 (local addresses only) and `av-muzica-d` 0.2.0 dials its gateway on the hotspot (the phone). Same
  line-JSON protocol either way.
- **0.7** (test 0e, buttons I-K): jumping in the queue without hearing every song on the way.
  - **I Diagnostic**: every metadata key, the session's and the playback state's extras, custom actions, the current
    queue item: is there a video id or a list id anywhere?
  - **J Rapid #N**: "next" until queue item #N (as E numbers it), the music stream muted meanwhile, each "next" as soon
    as YouTube Music moved (not every 600 ms). The car's "jump" uses this now.
    0.7.1: 0.7 waited for the target's queue id, which changes as the queue moves, and skipped to the end of the queue;
    now exactly (target - current) "next"s, stopping early on the target's title.
- **0.8** (the passenger's screen, with av_muzica 0.5.0): settings kept on the phone only - two playlists ("Noi",
  "Leila", by link) and the family's names for WhatsApp. Pairing: the car's app introduces itself with a token; the
  first time, this phone asks to accept it (the same 4-digit code shows on both screens) and sends nothing before that;
  "Uita masinile" forgets the accepted cars. The phone no longer dials (only the car calls). New commands: open / play a
  playlist or one of its songs (`watch?v=ID&list=PL`, any direction), search (YouTube Music's internal search, songs) and
  play a result. The state also carries the playlists, the open one, the search results and the family's last WhatsApp
  messages (read from notifications, kept in memory only).
  - **K Direct #N**: item #N's video id from the internal search (title + artist), then `playFromUri`: the time it
    takes and how many of the old queue's next 10 songs stay.

## Building on Linux without the Android SDK

`build-linux.sh`: compiles against Robolectric's `android-all` (Maven Central), dexes with `dalvik-dx`, writes the binary
manifest with `pyaxml` and signs (v2) with `apksig` 2.3.0. `TOOLS` is the folder with those jars and the small `Sign`
class (see the script). dx does not convert Java lambdas for Android, so the code uses anonymous classes (the script stops if a lambda gets in). The key (`release.p12`) is made on the first build and is not in the repo: an APK built with
another key cannot update this one (uninstall first).
