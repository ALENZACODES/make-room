# Make Room

Seat B1, six-seat dinner, mid-meal. The first frame is the room as it is, with the route blocked. The second is the same seat with the plan, and the route is open.

![Seat B1 before the plan](docs/b1-before.png)

![Seat B1 with the plan](docs/b1-after.png)


Make Room is a spatial app for PICO headsets. It looks at one dinner and asks a simple question: when everyone sits down and pulls their chairs out, can a guest still get to the seat they chose, leave on their own, and come back to the same seat?

Same table. Same seat. Nobody has to get up.

## Reading the model

Each chair carries its name, such as A1 or B3, on a small plate fixed to the front of its own backrest. The plate moves with the chair, so it cannot drift over another label. A navy plate with white text means the chair is kept tucked in. A white plate with navy text means the chair is pulled out. Each plate is narrower than its backrest, so neighbouring plates keep a visible gap between them.

A chair keeps the same size and the same plate size in every state: as it is, tucked in, after Undo, in the slide preview and after the slide. A unit test checks that the A3 boxes keep the same dimensions through these states.

When the route is blocked, one circled red X sits on the floor at the tightest point of the route. There are no other red marks on the chairs.

Before a chair slide is applied, the preview shows where the chair would go as a pale outline of the chair, with a narrow arrow marked 20 cm. The outline does not cover the real chair or its plate, and the arrow sits clear of the chair plates.

![Seat B2 mid-meal, route blocked, with the circled X at the tight spot](docs/blocked-route.png)

![Seat B2 with the plan applied and A2, A3 and B3 kept tucked in](docs/plan-applied.png)

![Slide preview with the outlined destination and the 20 cm arrow](docs/slide-preview.png)

When the Why panel is open, the panel leaves out the status lines that repeat what Why already says, so the explanation is shown in full.

## Life-size 1:1 floor mode and grabbable chairs

Inside the volumetric 3D window, press **Floor 1:1** to project the route corridor (91.5 cm clear width), the 152.5 cm door-turn circle, chair footprints and any blocked pinch point at true 1:1 physical scale directly onto the real room floor. The control bar moves to a compact strip at the top so the floor view stays clear, and **Tabletop** switches back to the miniature overview.

![Life-size 1:1 floor route and 152.5 cm turning circle projected onto the room floor](docs/floor-scale.png)

Every non-guest chair in the volumetric 3D view is grabbable using the PICO Spatial SDK drag gesture (`detectSpatialDragGesture`). Grabbing a chair and dragging it toward or away from the table tucks it in or pulls it out. Dragging sideways along the table slides it up to 20 cm. A red grab ring marks the active chair on the floor, and the route, clearance width and door-turn circle recalculate live on every move, with full Undo.

![Grabbing chair A3 in 3D space with live route recalculation](docs/grab-chair.png)

## Windows

The app opens the Room, with a three-step introduction on first launch. The controls sit in rows above the room, and the room stays in the centre. The Timeline and the Move Sheet open as a column beside the room, so the room stays visible while they are open. The Legend button opens the legend over a corner of the room.

- **Room** (opens first).
  - The dining room as a 3D model built from boxes, seen from above and to one side, or as a flat map seen from above.
  - Drag the 3D model to turn it, and use the zoom buttons or a pinch to zoom.
  - Chairs slide out as the Timeline moves from seated to mid-meal.
  - A navy line shows the route from the door to the chosen seat, and a dashed navy line shows the route back, in the 3D model and on the flat map, on the Return moment only.
  - A light band under the route shows the guest's full width, navy where the guest fits and red where it does not.
  - When the route is blocked, the part of the way the guest would go that is too narrow is drawn in red, and the narrowest gap is marked with a dimension line across it and its width in centimetres.
  - The drawn route starts at the door threshold, and a "Door" label sits outside the near wall.
  - The Room also has the four moment buttons.
  - The pale red floor marks where the guest does not fit: the clearance needed around the walls, the table and the chairs.
  - Pick a sample room, pick the guest's seat with the seat buttons or by tapping a chair in the room, and switch between the dinner as it is and the dinner with the plan.
  - Buttons switch between the 3D model, the flat map and Stand in the room.
  - An "Open 3D model window" button opens a separate volumetric `SpatialView` window built from native PICO 3D entities. It supports both the angled tabletop overview and the life-size **Floor 1:1** projection onto the real room floor. Chairs in the volume can be tapped to tuck or grabbed and dragged in 3D (`detectSpatialDragGesture`) to tuck, pull out or slide sideways while the route recalculates live. All actions stay undoable and verified on the official PICO Emulator.
  - The flat map is the same model seen from straight above.
  - **Stand in the room**, a view inside the Room. The camera stands 60 cm outside the door at an eye height of 120 cm, pitched down 15 degrees, and looks in through the doorway. It is drawn in perspective at life-size proportions, but a window that can be resized has no fixed physical scale.
- **Timeline**, a column beside the room, opened with the Timeline button. The separate side window sat mostly outside the emulator frame. Steps through the four moments of the dinner: arrival, seated, mid-meal with chairs pulled out, and return. Use the slider, the moment buttons, or Previous and Next. A table shows, for each moment, whether the route is open as it is and with the plan.
- **Move Sheet**, a column beside the room, opened with the Move Sheet button. The chosen plan in a few short lines, for example "3 people. Nobody gets up." and "Keep A2, A3 and B3 tucked in.", with the moments open, whether turning space is still limited, and the number of plans checked. "Compare other plans" opens a table of the other plans by people asked. It also lets you change the guest's width and turning space in 5 cm steps, and the plan is worked out again. Length is shown for reference.

All three windows share one state, so changing the seat, the moment or the plan in one window updates the others. While a new plan is being worked out, the Timeline and Move Sheet say so and do not show the previous seat's result. Plans for every seat of both sample rooms are worked out in the background when the app starts, so later seat changes are quick.

## What the solver does

- A room model with a table, chairs, other furniture, walls and the doorway, measured in centimetres.
- Four moments of the dinner: arrival, seated, mid-meal with chairs pulled out, and return.
- A floor grid route check, with 5 cm cells, from the doorway to the chosen seat and back. The route search gives cells with less free space than the turning radius a higher cost, which pulls the route away from furniture, though the drawn route can still run along the edge of the open floor. The grid route is straightened with Douglas-Peucker with a tolerance of one grid cell, and every point kept is a cell of the grid path, so the straightened route follows the grid path instead of cutting across it. If a straightened stretch loses more than one cell of clearance compared with the grid path, a grid-path cell is kept there and the stretch is split. Turns are counted on the straightened route. Corners that turn the same way and are within 60 cm of each other along the route count as one turn, and the turning space is read on that turn's own cells. A turn more than 150 cm from both the door and the seat needs the guest's turning space. Turns within 150 cm of the door or the seat are not part of that check. Instead, the app reports separately whether there is turning space within 150 cm of the door and of the seat, and says so when the route is open but turning there is tight. Using the 304.3.1 turning space for turns along the route is a stricter choice than the standard itself requires.
- When no route fits, a second search finds the way the guest would go if width did not matter, and the tightest point on it, with the width available there.
- A plan search that first looks for changes that ask nobody to stand up (other diners keep their chairs tucked in), then small sideways chair shifts. Plans are ranked by how many people are asked to keep a chair tucked in, then by how far furniture moves, then by spare clearance. The search keeps the best working plan for each number of people asked, and the Move Sheet lists them and says when asking more people gives turning space at the door and the seat and space beside the seat.

## Sample rooms

Two built-in dining rooms with fixed design measurements, so the app works without scanning:

- Six-seat dinner: room 480 x 475 cm, table 160 x 90 cm, three chairs on each long side.
- Four-seat room with sideboard: room 420 x 445 cm, table 160 x 90 cm, two chairs on each long side, a sideboard on the right wall.

With the default guest space, every seat in both rooms can be reached on arrival. In the six-seat room, mid-meal with chairs pulled out, the route is blocked for five of the six seats. For each blocked seat in both rooms, the search finds a plan where other diners keep their chairs tucked in. For seat B2, that is chairs A2, A3 and B3. For seat B2 mid-meal, the tightest point on the blocked route is 75 cm wide, against the 91.5 cm the guest needs.

## Guest space

The guest is described only by the space they need: width, length and turning space. The defaults come from the 2010 ADA Standards for Accessible Design (https://www.ada.gov/law-and-regs/design-standards/2010-stds/):

- Width 915 mm (36 inches), the minimum clear width of walking surfaces, section 403.5.1. The allowance in 403.5.1 for narrower stretches is not applied, so 915 mm is required along the whole route.
- Length 1220 mm (48 inches), the length of the minimum clear floor or ground space, section 305.3. Length is not used in the route check. It is used for a separate check that a clear space of the guest's width by length fits beside the chosen seat, and the Room says when it does not.
- Turning space 1525 mm (60 inches) diameter, the minimum circular turning space, section 304.3.1.

These are clearance values for routes and turning spaces, not measurements of any person. Width and turning space can be changed in the Move Sheet.

## Modules

- `core`: plain Kotlin. Room model, 5 cm floor grid, exact deterministic route check, plan search, 3D chair drag projection (`ChairDrag`), and the scene data the windows draw, including the boxes for the 3D model. Runs completely offline on-device with no network calls and 73 passing JUnit tests.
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
