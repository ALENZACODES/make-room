# Make Room, build r37

Make Room checks whether a wheelchair user can get from the door to a dinner seat and back, and finds the smallest set of chair changes that opens the route.

Source: https://github.com/ALENZACODES/make-room. The r37 source is the r36 commit 5143370 plus the changes in this build.

Previous score: 9.40.

## Changes in this build

- Capture hook. Debug builds only register a receiver for `dev.johnk.makeroom.FRAME`. `adb shell am broadcast -a dev.johnk.makeroom.FRAME -n dev.johnk.makeroom/.app.CaptureFrameReceiver --es frame 05` sets one of the eight frame states by running the same DinnerState actions the buttons use. The receiver is not in the release manifest.
- Capture script. `build-r37/capture-frames.ps1` sets frames 01 to 08, waits 4 seconds, and saves a screenshot and a UI dump for each.
- A3 IN is lowered and shifted left when A3 is tucked, so it no longer sits on the door-turn label.
- The B3 bend label is moved left and scaled down.
- The "20 cm" plate is smaller and moved further toward the front of the floor.
- The red floor arrow is drawn on the floor in front of the seats and raised to 52 cm.

Frames are cropped only, with no pixels painted over. The crop is (300, 180, 1960, 1780) of each 2160 by 2158 emulator screenshot.

## Capture

The first script run used an implicit broadcast. The system logged the broadcast, but the app stayed on the blocked state for all eight frames. Naming the receiver with `-n` fixed that. After that change, one script run captured all eight states, and the script was run again after the visual fixes. The model window has to be open first. The script does not open it.

## Frames

01. Blocked model. 75 cm available, 91.5 cm required. "3 tucks open the route across all 4 moments. No pair works."
02. After Apply all 3. Path open, door turn short. "Door turn · 13.5 cm short" is fully readable. B3 IN is above the door label.
03. After Undo. The blocked state is back.
04. A3 and A2 tucked. Route blocked at B3. "Door turn · 13.5 cm short" is fully readable and is not covered by A3 IN. "A3 IN" is mostly hidden behind the tucked chair: only "IN" shows. "B3 bend blocked" is fully inside the frame, including the X.
05. Slide destination, with the move preview on. "A3 IN" sits below the door-turn label and does not cover it. A small "B3" plate is partly hidden behind the top edge of the door-turn label. The "20 cm" plate is smaller, but it still sits on the front of the ghost chair and the dotted circle, and only "20" is easy to read. No red floor line or arrowhead is visible. A small red mark sits on the ghost seat.
06. A3 slid. "Door turn · 11 cm spare" is fully readable. A2 IN overlaps the lower edge of that label.
07. Why, with A3 slid. The Why text is present and readable. "A2 IN ←20" sits under the door-turn label.
08. Why, after sliding A3 back. "A3 IN" is hidden behind A2 IN.

## Panel-hidden test

Frame 05 does not pass. The panel is still shown. It reads "Hide moves" and "Slide A3 20 cm", and the chair buttons are visible.

## Clipped text and overlaps

- Frame 04: "B3 bend blocked" is not clipped. "A3 IN" is partly hidden by the chair, and only "IN" shows.
- Frame 05: a small "B3" plate is partly behind the door-turn label. The "20 cm" plate still covers part of the ghost chair. The red floor arrow is not visible.
- Frame 06: A2 IN overlaps the bottom of "Door turn · 11 cm spare".
- Frame 08: "A3 IN" is hidden behind A2 IN.
- The panel text is fully inside the crop.

## Tests

All 65 unit tests pass, with 0 failures and 0 errors. That is the previous 64 plus the new capture-frame test.

## Known limits

- The red floor arrow still does not show in frame 05.
- The "20 cm" plate is smaller but still overlaps the ghost chair.
- Frame 05 still shows the panel.
- The bedroom passthrough is still behind the model.
