# YTM test

A tiny Android test app: can a third-party app browse, search and play YouTube Music through its
media service, the way Android Auto does? Every step is written to an on-screen log ("Copiaza log" copies it).

Built without Gradle: aapt2 + javac + d8 + apksigner (see build.sh). The two classes under `android/support/` only
mirror the parcel format of androidx's MediaItem and ResultReceiver, for the search results.
