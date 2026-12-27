# AnonZero

A personal voice assistant for Android. Default name: Sofia.

**Download:** https://github.com/rentschlerm/AnonZero/releases/latest/download/sofia.apk

- `app/`: the Android app. It hears "Hey Sofia" and compares voices on the phone. The phone's own speech service turns commands into text. Commands are understood in English, Tagalog/Taglish and Bisaya.
- `web/index.html`: the chat page, which runs as a Claude artifact. The app opens it for conversation.
- `tools/`: model downloads, the name tests and the emulator tests. Models are fetched during the build and are not kept in git.

## Safety rules

- Calls, calendar additions and clearing a list wait for a yes.
- Texts are drafted, never sent.
- The voice check filters out other people. It is not a security lock.

## Next

A laptop or desktop server running a local AI model, linked privately to the phone.
