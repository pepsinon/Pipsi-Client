# Pepsi Client (private build)

This folder is a local, modified copy of:

- **Pepsi** by **SoftwareEngineerAndrew / engineerandrew**
- https://github.com/SoftwareEngineerAndrew/engineerClient

Original copyright and license notices are kept in the source tree, including
`src/adm/LICENSE` and `src/resources/assets/engineerclient/dtmap/LICENSE-dtMap.txt`.

## What was changed

- The mod display name is now **Pepsi Client**.
- Features I wanted.
- This project was made because I wanted to try to make a mod and engineerclient is way better than this.
- The Click GUI uses a Pepsi palette (blue, red, white on a dark navy) and
  square corners instead of rounded ones.
- The default Click GUI accent colour is Pepsi blue.
- The HUD theme gained a `PEPSI` palette; the tab list, scoreboard and hotbar
  have separate colours.
- A one-time migration switches an existing saved accent/theme to the Pepsi
  palette.
- The built jar is named `pepsiclient-...` so it is not mistaken for an
  official Pepsi build.

The gameplay code is otherwise the upstream code.

## Redistribution

The upstream repository does **not** declare an open-source license for the
Pepsi code. Its `fabric.mod.json` says `All-Rights-Reserved`, and GitHub
reports no license for the repository. The BSD 3-Clause file under `src/adm`
covers the ADM code bundled in that folder, not automatically the whole project.

That means:

- You may build and use this locally for yourself.
- Do **not** publish this jar or source publicly (GitHub, Modrinth, Discord,
  etc.) without written permission from the original author.
- If permission is given, keep the original copyright/license notices, credit
  the original project, and make clear that your version is an unofficial fork.

## Name

"Pepsi" is a trademark of PepsiCo. This is a private, personal build with no
affiliation with or endorsement by PepsiCo. Rename it before any public release.

This notice is not legal advice.
