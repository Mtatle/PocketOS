# Using PocketOS

Tap the round control to switch the hotspot. The ring fills when Android reports it active. **Refresh** updates mobile data since boot and, when available, the hotspot client count and interface traffic. The traffic counter can include local traffic. A dash means the reading is unavailable.

Calls and Messages open the apps selected in Android. **USB tethering** opens the phone’s tethering settings. USB internet also needs a working host network adapter and driver.

## Trusted Places

Open **PocketOS options → Trusted places** and save your current position at each place you want to use. Turn on **Automatic hotspot** and allow location access **all the time**. PocketOS keeps places on the phone. Android positioning follows the phone’s Location settings.

Arrival within 200 m and departure beyond 350 m start a 25-second settling period. Entering a trusted place turns the hotspot off. Leaving the last trusted place starts it once. Android may deliver location events later while idle.

Use the dashboard switch to override the current zone until the next confirmed crossing. The system’s no-client timer can shut the hotspot down without a restart. Monitoring resumes after the first unlock after a reboot. A fresh visit confirms eligibility for a departure action. Turn off **Automatic hotspot** to pause monitoring or use **Forget** to remove a saved position.

## Appearance

Choose Light, Dark, or Follow system from **Appearance**. Under **Status bar**, choose Hidden, PocketOS, or the system bar (labeled **Samsung** in the current build). When the bar is hidden, swipe down from the top to reveal it and reach the notification shade.

**Lock screen** can apply a separate PocketOS wallpaper and restore the prior one. Android still handles the clock, notifications, and authentication.
