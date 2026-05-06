# ✋ Gestures Air — Android

**Gestures Air** is an Android app that lets you control **Instagram Reels, TikTok, and YouTube Shorts** using hand gestures in front of your phone's front camera — no touching the screen needed.

---

## How it works

A floating overlay button sits on top of any app. It uses **MediaPipe Hand Landmarker** to detect your fingers in real time via the front camera, and fires swipe gestures through the Accessibility Service.

| Gesture | Action |
|---------|--------|
| ☝️ 1 finger (~0.3s) | Next Reel ▲ |
| ✌️ 2 fingers (~0.3s) | Previous Reel ▼ |

A progress indicator on the floating button shows how long you've held the pose before it fires.

---

## Requirements

- Android 8.0+ (API 26+)
- Android Studio Hedgehog (2023.1) or newer
- Front camera
- USB cable or WiFi debugging

---

## Setup

### Step 1 — Download the MediaPipe model

Download this file (~8 MB) and place it at `app/src/main/assets/hand_landmarker.task`:

```
https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task
```

### Step 2 — Open in Android Studio

```
File → Open → select the GesturesAir folder
```
Wait for Gradle sync to complete.

### Step 3 — Build & Run

1. Connect your Android phone via USB
2. Enable **Developer Options** + **USB Debugging** on the phone
3. Press the green ▶ **Run** button in Android Studio

### Step 4 — Grant permissions (one-time)

The app requires three permissions:

| Permission | Why |
|-----------|-----|
| Camera | To detect hand gestures |
| Display over other apps | For the floating overlay button |
| Accessibility Service | To simulate swipe gestures |

The app will guide you through each one on first launch.

---

## Usage

1. Open the app and tap **Start Gestures Air**
2. A small ✋ floating button appears — drag it anywhere on screen
3. Open Instagram / TikTok / YouTube and go to Reels / For You
4. Show 1 or 2 fingers to the front camera and hold briefly
5. To stop: tap **■ Stop** in the app or use the notification

---

## Built With

- [MediaPipe](https://mediapipe.dev/) — Hand landmark detection
- Kotlin — Android development
- Accessibility Service — Gesture simulation

---

## Author

**Bareq Maher** — [github.com/bareqmaher-arch](https://github.com/bareqmaher-arch)
