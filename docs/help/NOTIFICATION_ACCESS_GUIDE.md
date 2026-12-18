# Enabling Notification Access (Android 13+)

If **Allow notification access** is greyed out and says *"Controlled by restricted setting"*, Android is blocking it because AsteroidSync+ was installed directly from GitHub rather than the Google Play Store.

> **Which Android versions does this affect?**
> **Android 13, 14, 15, and newer** (Pixel, Samsung One UI 5+, Xiaomi HyperOS/MIUI 14+, OnePlus OxygenOS 13+, etc.). On **Android 12 and older**, you can flip the switch straight on without these extra steps.

---

### Why Is This Permission Important?

- **With Notification Access:** Phone alerts mirror to your watch, media metadata (song title, artist, play/pause) syncs, and dismissing a notification on your watch clears it on your phone.
- **Without it:** Time sync, weather, battery, Find My Watch, and the Watch Store still work — **but you will not receive phone notifications or Now Playing media info** on your watch.

*(AsteroidSync+ is 100% open-source and never sends your notifications to any server — they only go over local Bluetooth to your watch.)*

---

### Step-by-Step Fix

#### 1. Select AsteroidSync+
From the **Notification Access** screen, scroll to **Not allowed** and tap **AsteroidSync+**.

<img src="images/notification-access/step1-select-app.png" width="260" alt="Select AsteroidSync+ under Not allowed"/>

---

#### 2. Tap the Greyed-Out Switch
Even though **Allow notification access** is greyed out, **tap it anyway**. *(Android keeps the unlock option hidden until you try tapping this first.)*

<img src="images/notification-access/step2-tap-greyed-toggle.png" width="260" alt="Tap the greyed-out Allow notification access switch"/>

---

#### 3. Tap "Learn how to allow access"
When the **App was denied access** popup appears, **tap the underlined link `Learn how to allow access`** *(this opens [Google's Restricted Settings help page](https://support.google.com/android/answer/12623953) — tapping it makes sure Android registers the override)*.

<img src="images/notification-access/step3-tap-link.png" width="260" alt="Tap Learn how to allow access"/>

---

#### 4. Open Settings → Apps → AsteroidSync+
Open your phone's **Settings**, tap **Apps** *(or *Apps & notifications → See all apps* depending on your phone)*, find **AsteroidSync+**, and tap it to open **App info**.

<img src="images/notification-access/step4-open-apps.png" width="260" alt="Open Settings and tap Apps"/>

---

#### 5. Tap ⋮ → Allow Restricted Settings
In the top-right corner of **App info**, tap the **three dots (`⋮`)**, tap **Allow restricted settings**, and verify with your **fingerprint, PIN, or pattern**.

<img src="images/notification-access/step5-tap-three-dots.png" width="260" alt="Tap the three-dot menu in the top-right corner of App info"/>

---

#### 6. Turn On Notification Access
Go back to **Notification Access → AsteroidSync+**. The **Allow notification access** switch is now unlocked — flip it **ON** and tap **Allow**.

<img src="images/notification-access/step6-enable-access.png" width="260" alt="Toggle Allow notification access ON"/>

---

#### 7. Return to AsteroidSync+
Switch back to **AsteroidSync+** — **Notification Access** will now show as granted.

---

### Troubleshooting
- **Don't see the `⋮` three-dot menu?** Make sure you tapped the greyed-out switch in **Step 2** and the link in **Step 3** first. On some **Xiaomi / HyperOS** phones, *"Allow restricted settings"* sits at the very bottom of **App info** instead of the top-right menu.
- **Still greyed out after allowing?** Force stop **AsteroidSync+** in **App info** (or restart your phone) and try **Step 6** again.
