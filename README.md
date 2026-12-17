# Daily To-Do List & Reminder App (Work in Progress)

A Kotlin-based Android productivity app designed to help users manage daily tasks, smart reminders, and schedules effortlessly — built with a focus on clean UI and AI-assisted task creation.

## Current Features
- **AI Task Helper (`AiTaskHelper`):** Smart assistance for managing and organizing tasks (actively exploring photo-to-task extraction).
- **Smart Reminders & Scheduling:** Reliable task notifications using `ReminderScheduler` and `TaskReminderReceiver`, plus `TaskBootReceiver` so reminders persist even after device restarts.
- **Timeline View:** Clean, chronological task layout powered by a custom `TimelineTaskAdapter`.
- **Backup & Restore:** Local data persistence with JSON-based backup management (`BackupManager`).
- **Light & Dark Theme Support:** Seamless theme switching for comfortable day/night usage.
- **Multi-Item Deletion:** Quickly select and delete multiple tasks at once.

## Tech Stack
- **Language:** Kotlin
- **Platform:** Android SDK
- **Key Components:** Fragments, ListView Adapters, BroadcastReceivers, Scheduling, JSON Persistence

## Upcoming Updates (Roadmap)
- Replace default icon with a custom-designed original app icon.
- Refactor architecture beyond JSON storage (proper separation of concerns, background handling, null safety & cleaner states).
- Full photo-to-task AI extraction feature.
- UI/UX polish and customization options ahead of Google Play Store release.

*Note: This project is actively being updated as I learn and implement new Android architecture concepts.*
