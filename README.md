# MergeBot

Free, fully on-device auto-merger for merge games (car merge, animal merge, etc.).
No API keys, no internet, no ads. Android 11+.

## Get the APK
1. Push this repo to GitHub (branch `main`).
2. Actions tab → **Build APK** runs automatically (or press *Run workflow*).
3. Download `app-debug.apk` from the **Releases → latest** page (or the run's *Artifacts*) and install it.

## Use
1. Open MergeBot → **Open Accessibility settings** → enable MergeBot.
   (If greyed out: App info → ⋮ → *Allow restricted settings*.)
2. Open the game. A floating panel appears (drag it by its title).
3. Set **Rows / Cols** to the board size, tap **Set board** and tap the centre of the top-left slot, then the bottom-right slot.
4. Optional: **Set buy** → tap the game's buy/spawn button.
5. Tap the **ON/OFF** button (always visible, even when the panel is collapsed with ▾).

The panel only appears inside the game (it remembers the game when you tap **Set board**), and the bot pauses by itself when you leave the game, e.g. during an ad, and resumes when you come back. **Long-press the panel title** to close it; it returns next time you open the game.

## How it works
Screenshot (AccessibilityService.takeScreenshot; not screen sharing or recording, nothing leaves the phone) → each slot shrunk to a 16×16 thumbnail →
flat thumbnails = empty slot; two near-identical thumbnails = mergeable pair → drag one onto the other
(dispatchGesture) → wait for the animation → repeat. If nothing merges, it taps Buy while there are empty slots.
Works for any game where identical items merge on a grid. Tune **Tol** if it merges wrong things (lower) or misses pairs (higher).
