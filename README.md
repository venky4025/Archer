# Archer Mileage

An Android app that records your drives automatically and emails you a
weekly mileage log for expenses, using the CRA per-kilometre rates.

## What it does

- **Detects drives on its own.** Android tells the app when you get into a
  vehicle. The app then records the route with GPS until you get out (or the
  car stays still for 10 minutes). GPS is off the rest of the time, so battery
  use is low.
- **Keeps a trip log.** Each trip has its date, times, start and end
  addresses and kilometres. Tap a trip to mark it **Business** or
  **Personal**, add the business purpose, fix the distance, or delete it.
- **Emails a report every Monday morning.** It covers the previous Monday to
  Sunday: a summary in the email body and the full log as a CSV attachment.
  Trips you haven't classified yet are highlighted and left out of the
  allowance.
- **Uses CRA rates.** The 2026 rates are built in: 73¢/km for the first
  5,000 business km in the year, then 67¢/km (77¢/71¢ in the territories).
  The count of business km restarts each January 1. You can change the rates
  in Settings when CRA publishes new ones.

## Build and install

1. Install [Android Studio](https://developer.android.com/studio).
2. Open this folder (File → Open). Let Gradle sync; it downloads the
   dependencies.
3. On your phone, turn on Developer options and USB debugging, plug it in,
   and press **Run**. Or use Build → Build APK(s) and copy the APK to the
   phone.

The app needs Android 10 or newer.

## First-time setup in the app

The main screen shows a checklist until everything is done:

1. **Location, activity and notifications.** Tap Allow and accept each prompt.
2. **Location "Allow all the time".** Android sends you to a settings page;
   pick *Allow all the time*. Without this, drives can't be recorded while
   the app is closed.
3. **Battery: don't restrict.** Lets the app run between drives. On Samsung,
   Xiaomi and some other phones also check
   Settings → Apps → Archer Mileage → Battery and set it to *Unrestricted*.
4. **Weekly email.** In Settings, enter:
   - **Send report to:** where you want the report.
   - **Your email address** and an **app password** to send it from.
     For Gmail or Google Workspace, turn on 2-step verification, then create
     an app password at <https://myaccount.google.com/apppasswords>.
     Leave the server as `smtp.gmail.com`, port `587`.
     For another provider, use its SMTP server and port.
   - Tap **Send last week's report now** to check it works.

If email isn't set up, or keeps failing, the app shows a notification on
Monday instead. Tapping it opens the share sheet with the CSV.

## Notes on the CRA rules

- The CRA expects a logbook with the date, destination, purpose and
  kilometres of each business trip. The CSV has all of these once you fill in
  the purpose. The CRA also wants the odometer reading at the start and end
  of the year; note those yourself.
- The per-km rate is what an employer can reimburse tax-free. If you're
  self-employed you usually deduct actual car costs × your business-use
  share, and this log gives you that share. Check with your accountant.

## Privacy

Trips, addresses and the email password stay on the phone, in the app's
private storage. The only data that leaves the phone is the weekly email,
sent through your own mail account, and the address lookups the phone's
geocoder does. Deleting the app deletes everything.

## How it's built

| Part | File |
| --- | --- |
| Drive detection (Activity Recognition API) | `tracking/ActivityTransitions.kt`, `tracking/TransitionReceiver.kt` |
| GPS recording (foreground service) | `tracking/TripRecordingService.kt` |
| Trip storage (Room) | `data/` |
| Weekly job (WorkManager, Mondays ~8:00) | `report/ReportScheduler.kt`, `report/ReportWorker.kt` |
| Report, CRA rates, email | `report/ReportBuilder.kt`, `report/RateCalculator.kt`, `report/EmailSender.kt` |
| Screens (Jetpack Compose) | `ui/` |
