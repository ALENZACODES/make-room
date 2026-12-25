# Make Room

Make Room is a spatial app for PICO headsets. It looks at one dinner and asks a simple question: when everyone sits down and pulls their chairs out, can a guest still get to the seat they chose, leave on their own, and come back to the same seat?

Same table. Same seat. Nobody has to get up.

## Windows

The app opens three windows, with a three-step introduction on first launch.

- **Room** (opens first). The dining room as a 3D model built from boxes, seen from above and to one side, or as a flat map seen from above. Drag the 3D model to turn it, and use the zoom buttons or a pinch to zoom. Chairs slide out as the Timeline moves from seated to mid-meal. A navy line shows the route from the door to the chosen seat, and a dashed navy line on the flat map shows the route back. When the route is blocked, the way the guest would go is drawn in red, and the tightest point is marked with its width in centimetres. The pale red floor marks where the guest does not fit: the clearance needed around the walls, the table and the chairs. Pick a sample room, pick the guest's seat with the seat buttons or by tapping a chair in the room, and switch between the dinner as it is and the dinner with the plan. Buttons switch between the 3D model, the flat map and Stand in the room. The flat map is the same model seen from straight above.
- **Timeline**, to the left of the Room. Steps through the four moments of the dinner: arrival, seated, mid-meal with chairs pulled out, and return. Use the slider, the moment buttons, or Previous and Next. A table shows, for each moment, whether the route is open as it is and with the plan.
- **Move Sheet**, to the right of the Room. The chosen plan as a short list, for example "Chair A2 stays tucked in", with the count of people asked to keep a chair tucked in, the number of plans checked, and the blocked moments before and after. It also lets you change the guest's width and turning space in 5 cm steps, and the plan is worked out again. Length is shown for reference.
- **Stand in the room**, a third view inside the Room. The camera stands 60 cm outside the door at an eye height of 120 cm, pitched down 15 degrees, and looks in through the doorway. It is drawn in perspective at life-size proportions, but a window that can be resized has no fixed physical scale.

All three windows share one state, so changing the seat, the moment or the plan in one window updates the others. While a new plan is being worked out, the Timeline and Move Sheet say so and do not show the previous seat's result. Plans for every seat of both sample rooms are worked out in the background when the app starts, so later seat changes are quick.

## What the solver does

- A room model with a table, chairs, other furniture, walls and the doorway, measured in centimetres.
- Four moments of the dinner: arrival, seated, mid-meal with chairs pulled out, and return.
- A floor grid route check, with 5 cm cells, from the doorway to the chosen seat and back. The route keeps to the open middle of a passage. The grid route is straightened into straight stretches before it is drawn, and turns are counted on the straightened route. A turn more than 150 cm from both the door and the seat needs the guest's turning space. Turns within 150 cm of the door or the seat are not part of that check. Instead, the app reports separately whether there is turning space within 150 cm of the door and of the seat, and says so when the route is open but turning there is tight. Using the 304.3.1 turning space for turns along the route is a stricter choice than the standard itself requires.
- When no route fits, a second search finds the way the guest would go if width did not matter, and the tightest point on it, with the width available there.
- A plan search that first looks for changes that ask nobody to stand up (other diners keep their chairs tucked in), then small sideways chair shifts. Plans are ranked by how many people are asked to keep a chair tucked in, then by how far furniture moves, then by spare clearance.

## Sample rooms

Two built-in dining rooms with fixed design measurements, so the app works without scanning:

- Six-seat dinner: room 480 x 475 cm, table 160 x 90 cm, three chairs on each long side.
- Four-seat room with sideboard: room 420 x 445 cm, table 160 x 90 cm, two chairs on each long side, a sideboard on the right wall.

With the default guest space, every seat in both rooms can be reached on arrival. In the six-seat room, mid-meal with chairs pulled out, the route is blocked for five of the six seats. For each blocked seat in both rooms, the search finds a plan where other diners keep their chairs tucked in. For seat B2, that is chairs A2 and A3, across the table. For seat B2 mid-meal, the tightest point on the blocked route is 75 cm wide, against the 91.5 cm the guest needs.

## Guest space

The guest is described only by the space they need: width, length and turning space. The defaults come from the 2010 ADA Standards for Accessible Design (https://www.ada.gov/law-and-regs/design-standards/2010-stds/):

- Width 915 mm (36 inches), the minimum clear width of walking surfaces, section 403.5.1.
- Length 1220 mm (48 inches), the length of the minimum clear floor or ground space, section 305.3. Length is shown for reference and is not used in the route check.
- Turning space 1525 mm (60 inches) diameter, the minimum circular turning space, section 304.3.1.

These are clearance values for routes and turning spaces, not measurements of any person. Width and turning space can be changed in the Move Sheet.

## Modules

- `core`: plain Kotlin. Room model, grid, route check, plan search, and the scene data the windows draw, including the boxes for the 3D model. No headset libraries, so it runs and tests on a normal computer.
- `app`: the PICO Spatial SDK app (Kotlin, SpatialUI) with the windows. The 3D model, the flat map and Stand in the room are drawn in perspective on one canvas, from the room and scene data that `core` produces.

## Build

Needs JDK 21 and the Android SDK with platform 35.

```
./gradlew :core:test
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Running it needs a PICO OS 6 device or the official PICO Emulator.

## Licence

MIT. See LICENSE. Parts of the build setup come from the PICO Spatial SDK Samples; see NOTICE.
