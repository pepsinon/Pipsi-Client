# Pipsi Client

Pipsi client is a mod built from https://github.com/SoftwareEngineerAndrew/engineerClient and rest built with claude.
A private, Pepsi-themed client for Hypixel SkyBlock dungeons, built on Pepsi's engine
(see `FORK-NOTICE.md` for what that means and what may and may not be done with the code).

Builds live on this repo's `release-<minecraft-version>` releases: the jar is built here by the
release workflow on every push to `main`.

## Building it yourself

```sh
gradle build -x test
```

Java 25, Gradle 9.9.x. The jar lands in `build/libs/`.
