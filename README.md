# Subway Auto Pilot 2.0

Experimental bot for Subway Surfers (`com.kiloo.subwaysurf`), Android 11+.

## Build
Push this folder to GitHub. Open **Actions > Build APK**, then download the `SubwayAutoPilot-APK` artifact and unzip it.
Uninstall older builds first.

## Use
1. Open the app and tap **ENABLE AUTO PILOT + OVERLAY**, then turn the service on.
   If it is greyed out: **APP INFO > menu > Allow restricted settings**.
2. Open the game and start a run.
3. Tap **START** on the floating panel while in the center lane. Tap **STOP** to end.

The overlay is an accessibility overlay, so no separate "Display over other apps" permission is needed.

## Log
The app keeps a private log (about 400 KB at most). Use **COPY LOG** to share it.

## Limits
Obstacle detection is a simple color and edge heuristic. It will crash into things.
Automating the game may break its terms, so avoid leaderboards and accounts you care about.

## Logic test
    javac -d /tmp/bt app/src/main/java/com/marcosandriel/subwayautopilot2/Brain.java tests/BrainTest.java
    java -cp /tmp/bt com.marcosandriel.subwayautopilot2.BrainTest
