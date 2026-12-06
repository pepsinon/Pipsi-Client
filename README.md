# Pipsi Client

Pipsi client is a mod built from https://github.com/SoftwareEngineerAndrew/engineerClient and rest built with claude.
A private, Pepsi-themed client for Hypixel SkyBlock dungeons, built on Pepsi's engine
(see `FORK-NOTICE.md` for what that means and what may and may not be done with the code).

Every push to `main` builds the client, and a release is published by hand from
Actions → Release → Run workflow. The newest jar is always at
https://github.com/pepsinon/Pipsi-Client/releases/latest. The in-game update checker points at the
same releases, so a new build shows up in chat.

## Building it yourself

```sh
gradle build -x test
```

Java 25, Gradle 9.9.x. The jar lands in `build/libs/`.
