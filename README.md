# Make Room

Make Room is a spatial app for PICO headsets. It looks at one dinner and asks a simple question: when everyone sits down and pulls their chairs out, can a guest still get to the seat they chose, leave on their own, and come back to the same seat?

Same table. Same seat. Nobody has to get up.

## Windows

The app opens three windows.

- **Room** (opens first). A top-down view of the dining room. The red tint marks floor the guest cannot reach. The navy line is the route from the door to the chosen seat, the dashed line is the route back, and a red line means the route is blocked. Pick a sample room, pick the guest's seat by pinching a chair or using the seat buttons, and switch between the dinner as it is and the dinner with the plan. Buttons open the other two windows, which sit to the left and right of the Room.
- **Timeline**. Steps through the four moments of the dinner: arrival, seated, mid-meal with chairs pulled out, and return. Use the slider, the moment buttons, or Previous and Next. A table shows, for each moment, whether the route is open as it is and with the plan.
- **Move Sheet**. The chosen plan as a short list, for example "Chair A2 stays tucked in", with the count of people asked to keep a chair tucked in, the number of plans checked, and the blocked moments before and after. It also lets you change the guest's width, length and turning space in 5 cm steps, and the plan is worked out again.

All three windows share one state, so changing the seat, the moment or the plan in one window updates the others.

## What the solver does

- A room model with a table, chairs, other furniture, walls and the doorway, measured in centimetres.
- Four moments of the dinner: arrival, seated, mid-meal with chairs pulled out, and return.
- A floor grid route check, with 5 cm cells, from the doorway to the chosen seat and back. The route keeps to the open middle of a passage, and each turn along the way needs the guest's turning space.
- A plan search that first looks for changes that ask nobody to stand up (neighbours keep their chairs tucked in), then small sideways chair shifts. Plans are ranked by how many people are asked to keep a chair tucked in, then by how far furniture moves, then by spare clearance.

## Sample rooms

Two built-in dining rooms with fixed design measurements, so the app works without scanning:

- Six-seat dinner: room 480 x 475 cm, table 160 x 90 cm, three chairs on each long side.
- Four-seat room with sideboard: room 420 x 445 cm, table 160 x 90 cm, two chairs on each long side, a sideboard on the right wall.

With the default guest space, every seat in both rooms can be reached on arrival. In the six-seat room, mid-meal with chairs pulled out, the route is blocked for five of the six seats. For each blocked seat in both rooms, the search finds a plan where one or two neighbours keep their chairs tucked in.

## Guest space

The guest is described only by the space they need: width, length and turning space. The defaults come from the 2010 ADA Standards for Accessible Design (https://www.ada.gov/law-and-regs/design-standards/2010-stds/):

- Width 915 mm (36 inches), the minimum clear width of walking surfaces, section 403.5.1.
- Length 1220 mm (48 inches), the length of the minimum clear floor or ground space, section 305.3. Length is not used in the route check yet.
- Turning space 1525 mm (60 inches) diameter, the minimum circular turning space, section 304.3.1.

These are clearance values for routes and turning spaces, not measurements of any person. All three can be changed in the Move Sheet.

## Modules

- `core`: plain Kotlin. Room model, grid, route check, plan search, and the scene data the windows draw. No headset libraries, so it runs and tests on a normal computer.
- `app`: the PICO Spatial SDK app (Kotlin, SpatialUI) with the three windows.

## Build

Needs JDK 21 and the Android SDK with platform 35.

```
./gradlew :core:test
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Running it needs a PICO OS 6 device or the official PICO Emulator.

## Licence

MIT. See LICENSE. Parts of the build setup come from the PICO Spatial SDK Samples; see NOTICE.
