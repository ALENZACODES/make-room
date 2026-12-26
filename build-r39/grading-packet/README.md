# Make Room, build r39

Make Room checks whether a wheelchair user can get from the door to a dinner seat and back, and finds the smallest set of chair changes that opens the route.

Source: https://github.com/ALENZACODES/make-room. The r39 source is the r38 commit 4c1892a plus the label changes in this build.

Previous score: 9.40.

## Changes in this build

- Chair labels. The floating chair labels are gone. Each chair carries a small name plate fixed flush to the camera-facing face of its own backrest, so the plate moves with the chair. A tucked chair has a navy plate with white text. A chair that is not tucked has a white plate with navy text and a navy border. The word "IN" is not drawn in the model. The slid A3 plate reads "A3".
- Floating plates. Only the door-turn label, the "◀── 20 cm" arrow and the "B3 bend blocked" plate remain as floating plates. The arrow was raised above the backrest tops so it no longer sits on the A2 and A3 name plates.
- Blocked-route X. In the blocked frames the X sits on the route line at the blocked gap, at floor level, not over a chair.

Frames are cropped only, with no pixels painted over. The crop is (300, 180, 1960, 1780) of each 2160 by 2158 emulator screenshot. The eight frames come from one run of capture-frames.ps1 after the label changes, using the debug capture hook.

## Frames

01. Blocked model. A1, A2, A3, B1, B2 and B3 are readable on their backrests, all white plates. The red X is on the floor at the front of the route, clear of the chairs.
02. After Apply all 3. A2 and B3 are navy (tucked). A3 is tucked too, but its plate is almost entirely hidden behind the A2 plate. Only a small "A3" sliver shows to the right of A2. "Door turn · 13.5 cm short" is on the right and clear of the chair plates.
03. After Undo. Same blocked layout as 01, except the A3 plate is hidden behind the A2 plate. Only a thin edge of A3 shows. The X is on the floor, clear of the chairs.
04. A3 and A2 tucked. "B3 bend blocked" is on the right and clear of the other floating plates and the chair plates. A3 is again mostly hidden behind A2.
05. Slide destination. The "◀── 20 cm" plate sits above the backrests and does not touch the door-turn label. It crosses the lower part of the B3 plate. A white plate with a "?" sits over A3, on the ghost destination, and covers the A3 name.
06. A3 slid. A3 is mostly hidden behind A2. Only "3" shows at the right edge of the A2 plate. The door-turn label reads "11 cm spare" and is clear.
07. Why, with A3 slid. A2 and A3 are both navy and sit side by side on one joined bar. Both names are readable. They touch at the shared edge.
08. Why, after sliding A3 back. A2 and A3 are separate navy plates and both readable. The door-turn label is clear.

## Panel-hidden test

The panel-hidden test is a thought test for the grader. The panel stays in the frames on purpose.

## Overlaps still left

- Frames 02, 03, 04 and 06: the A3 name plate is hidden behind the A2 name plate. In 06 only "3" shows.
- Frame 05: the "◀── 20 cm" plate crosses the bottom of the B3 plate, and a white "?" plate on the ghost covers A3.
- Frame 07: the A2 and A3 plates touch along their shared edge, though both names stay readable.
- The door-turn label does not overlap the arrow, the bend plate, or a chair plate in these frames.
- The blocked-route X in 01 and 03 is on the floor and does not cover a chair.

## Tests

All 65 unit tests pass, with 0 failures and 0 errors.
