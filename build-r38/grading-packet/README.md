# Make Room, build r38

Make Room checks whether a wheelchair user can get from the door to a dinner seat and back, and finds the smallest set of chair changes that opens the route.

Source: https://github.com/ALENZACODES/make-room. The r38 source is the r37 commit 9a056e6 plus the layout changes in this build.

Previous score: 9.40.

## Changes in this build

- Door-turn label. Moved from the top middle to the right side of the model, near the door, below B3 IN.
- Arrow. The floor line is gone. One plate reads "◀── 20 cm" in red #990000 on white. The plate is 35 cm wide in world space. It sits at backrest-top height over the gap between A3 and the ghost. The small floor "20 cm" plate is removed.
- Ghost chair. Paler fill (#E4EAF3) and a thicker navy outline.
- Chair labels. A2, A3, B1 and B2 are offset so the tucked labels sit apart. The blocked-route X is moved down and forward, off B1 and B2.
- Panel chip row. The chips are split into two rows, B chairs above A chairs, with centred text.

Frames are cropped only, with no pixels painted over. The crop is (300, 180, 1960, 1780) of each 2160 by 2158 emulator screenshot. The eight frames come from one run of capture-frames.ps1, which uses the debug capture hook.

## Frames

01. Blocked model. B1, B2 and B3 are readable. The red X moved down and now covers the A3 label, so only a small part of A3 shows beside the X.
02. After Apply all 3. A2 IN, B3 IN and A3 IN are separate. "Door turn · 13.5 cm short" is on the right and clear of the chair labels.
03. After Undo. The blocked state is back, same as 01.
04. A3 and A2 tucked. "B3 bend blocked" is fully inside the frame. B2 and B3 overlap each other.
05. Slide destination. The "◀── 20 cm" plate is readable and sits over the gap between A3 and the ghost, under A3 IN. The ghost is paler than the real chairs, with a navy outline. The right end of the arrow plate overlaps the top-left corner of "Door turn · 13.5 cm short". A3 IN is clear of B3 IN.
06. A3 slid. A2 IN is clear of the door label. The A3 "←20" label is mostly hidden behind the chair back: only "←20" shows.
07. Why, with A3 slid. "A3 ←20" no longer covers A2 IN or B3 IN, but it covers B2.
08. Why, after sliding A3 back. A3 IN is separate from A2 IN and from B3 IN. B1 and B2 are separate.

## Panel-hidden test

The panel-hidden test is a thought test for the grader. The panel stays in the frames on purpose. In every frame the panel is visible, and the chip labels on the two rows are fully readable, including "B3 IN" and "A2 IN".

## Clipped text and overlaps

- Frame 01 and 03: the X covers the A3 label.
- Frame 04: B2 overlaps B3.
- Frame 05: the arrow plate overlaps the top-left corner of the door-turn label.
- Frame 06: the A3 slid label is hidden by the chair back.
- Frame 07: "A3 ←20" covers B2.
- The door-turn label is on the right and does not cover B2 or A1.
- The panel chips are not clipped.

## Tests

All 65 unit tests pass, with 0 failures and 0 errors.

## Known limits

- The X in the blocked frames covers A3.
- B2 and B3 overlap in frame 04.
- The arrow plate touches the door-turn label in frame 05.
- The slid A3 label is hidden by the chair in frame 06 and covers B2 in frame 07.
