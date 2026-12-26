# The touchpad

The touchpad works as the touchpad of a laptop, with one or two fingers. The three mouse buttons are
above it, the wheel area along its right edge.

## Move and click

| Gesture | Does |
|---|---|
| slide a finger on the touchpad | moves the pointer |
| tap the touchpad | left click |
| double tap the touchpad | double click |
| tap the touchpad with two fingers | right click |
| tap a mouse button | a click of that button (left, middle, right) |
| double tap a mouse button | a double click of that button |

The pointer moves **relative** to where it is, as with a mouse: lift the finger and slide again
to go further.

## Scroll

Slide a finger **up or down the wheel area**, the strip along the right edge of the touchpad.
The faster the finger, the further it scrolls.

To scroll with **two fingers** instead, **anywhere on the touchpad**, set the wheel area width to 0:
the area goes away, and the touchpad takes the whole width.

## Ctrl + click, Ctrl + wheel

Tap **Ctrl**, **Alt**, **⊞** (**⌘** on a Mac) or **Shift** on the keyboard, then click: the click goes
with it. **Ctrl + click** adds a file to the selection or opens a link in a new tab (**⌘ + click** on a
Mac), **Shift + click** selects a range. As for the keys, it holds for **one** click: tap Ctrl again
before the next one.

With **Ctrl** armed, the wheel **zooms**, until you lift the finger. (Not on a Mac:
browsers there do not zoom with ⌘ and the wheel, with a real mouse either.)

Locked Shift (Caps Lock) changes nothing here, and neither does a modifier while a button is held down
(drag and drop).

## Drag and drop, select

A **long press on a mouse button** keeps it **held down**: the button turns to the locked colour
and shows a padlock. Then:

1. move the pointer with the touchpad: the button stays down, as if you held it;
2. **tap the touchpad**, or tap the button again, to release it.

To move a window, select text, or drag a file: long press on the left button, slide, tap.

If the connection is lost meanwhile (Wi-Fi cut, phone switched off), the computer releases the
button by itself, within some ten seconds, and the padlock goes away.

## Settings

**Settings > Pointer and wheel**:

| Setting | What it changes |
|---|---|
| Pointer speed | how far the pointer goes for the same finger travel |
| Wheel area width | the width of the wheel area, in dp (1 dp ≈ 0.16 mm), a third of the touchpad at most; 0 to scroll with two fingers instead |
| Wheel notch travel | how far the finger travels for one notch of the wheel |
| Wheel acceleration | how much a fast finger scrolls further |
| Double click delay | the longest time the two taps of a double click may take; 0 to let the computer decide, see below |
| Long press delay | how long to press a mouse button to hold it down |
| Click tolerance | how far a finger may move during a tap and still click |
| Touchpad vibration | a short vibration on each click, in ms; 0 for none |

**Double click delay at 0**: each tap is sent at once as a click, and the computer recognizes the
double clicks with its own setting, as with a mouse. Single clicks lose their short delay, and a
triple click works too (to select a paragraph). Try it if your double taps often give a single click.
