# Make Room

Make Room is a spatial app for PICO headsets. It looks at one dinner and asks a simple question: when everyone sits down and pulls their chairs out, can a guest still get to the seat they chose, leave on their own, and come back to the same seat?

Same table. Same seat. Nobody has to get up.

## What works now

- A room model with a table, chairs, walls and the doorway, measured in centimetres.
- Four moments of the dinner: arrival, seated, mid-meal with chairs pulled out, and return.
- A floor grid route check from the doorway to the chosen seat and back. Turns need enough open space for the guest to turn.
- A plan search that first looks for changes that ask nobody to stand up, then small chair shifts. Plans are ranked by how many people are asked to keep a chair tucked in, then by how far furniture moves, then by spare clearance.
- One built-in sample dining room with six seats.

On the sample room, with the placeholder guest size, the route is open to every seat on arrival. Mid-meal, with chairs pulled out, the route is blocked for five of the six seats. For each blocked seat the search finds a plan where one or two neighbours keep their chairs tucked in.

## Guest size

The guest is described by width, length and turning space, and these can be changed. The default numbers are placeholders for testing. They will be replaced with values from a published accessibility standard, cited in the app.

## Modules

- `core`: plain Kotlin. Room model, grid, route check and plan search. No headset libraries, so it runs and tests on a normal computer.
- `app`: the PICO Spatial SDK app (Kotlin, SpatialUI). It opens one panel that runs the solver on the sample room and lists the result for each seat. The Room, Timeline and Move Sheet windows come next.

## Build

Needs JDK 21 and the Android SDK with platform 35.

```
./gradlew :core:test
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Running it needs a PICO OS 6 device or the official PICO Emulator.

## Licence

MIT. See LICENSE. Parts of the build setup come from the PICO Spatial SDK Samples; see NOTICE.
