# RESOUND DRUM — Android app

Native Android photo and video library for Resound Drum. This repository is set up to build a debug APK automatically with GitHub Actions.

## App features in this starter
- Android app name: **Resound Drum**
- Launcher icon: the full silver/chrome Resound Drum and Bugle Corps emblem supplied by the project owner
- Firebase email/password sign-in
- No public registration screen
- Admin-only account creation through a Firebase callable Cloud Function
- Photo and video upload to Firebase Storage
- Video duration limit in the app: **5 minutes** (3-minute videos are allowed)
- Shared signed-in media library
- Firestore media metadata
- Firebase Firestore and Storage security rules

## Build the APK using GitHub
1. Create a new GitHub repository, for example `resound-drum-android`.
2. Upload all files and folders from this project to the repository root. Keep the `.github/workflows/android-build.yml` path intact.
3. Open the repository's **Actions** tab.
4. Select **Resound Drum - Build Android APK** and run it, or push a commit to `main`.
5. Wait for the workflow to finish successfully.
6. Open the completed workflow run and download the artifact named **ResoundDrum-debug-APK**.
7. Extract the artifact ZIP. The APK inside is `app-debug.apk`.

### Important: Firebase configuration
The repository contains `app/google-services.json.example` only so GitHub can compile the project without exposing your Firebase credentials. With this example configuration, the APK can be built but Firebase login, uploads, and user creation will **not** connect to your real backend.

To make the app work with your own Firebase project:
1. Create a Firebase project at https://console.firebase.google.com/
2. Add an Android app with package name exactly `com.resounddrum.app`.
3. Download the real `google-services.json`.
4. In GitHub, open **Settings → Secrets and variables → Actions → New repository secret**.
5. Name the secret `GOOGLE_SERVICES_JSON_BASE64`.
6. Convert the JSON file to Base64 on your computer:
   - Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json"))`
   - macOS/Linux: `base64 -i google-services.json`
7. Paste the resulting Base64 text as the secret value.
8. Run the GitHub Actions workflow again. The workflow will use the real Firebase config.

Do not commit `google-services.json`, service-account keys, passwords, or private signing keys to a public repository.

## Firebase backend setup
Enable **Email/Password** in Firebase Authentication. Create a Firestore database and Firebase Storage bucket. Then deploy the included rules and Cloud Function from a trusted computer with Node.js 20 and Firebase CLI:

```bash
npm install -g firebase-tools
firebase login
firebase use --add
cd functions
npm install
npm run build
cd ..
firebase deploy --only firestore:rules,storage,functions
```

Create the first admin account manually in Firebase Console → Authentication → Users → Add user. Copy that account's UID. Install `firebase-admin` in a secure local folder and configure Application Default Credentials with a service-account key kept outside this repository. Then run:

```bash
node scripts/set-admin.js YOUR_ADMIN_UID
```

Sign out and sign back in on the Android app so it refreshes the admin claim. The **Add user** button is shown only to accounts with the admin custom claim.

## Security and behavior notes
- Users cannot self-register in the app.
- Only an account with the Firebase `admin: true` custom claim can call the `createUser` function.
- The current library is shared among authenticated users. Admins can manage media according to the included rules.
- Uploads are placed under each uploader's UID.
- The 5-minute video duration check is currently performed by the Android client. A production release should also validate media duration server-side because a modified client could bypass client-side checks.
- Firebase Storage has usage limits and may incur charges. Review Firebase pricing and set budget alerts before inviting members.
- This is a starter implementation, not a finished production cloud-drive service. It still needs production testing, upload progress/retry, media thumbnails, album/folder management, and stronger server-side validation.

## Technical details
- Kotlin
- Jetpack Compose
- Android Gradle Plugin 8.7.3
- Gradle 8.9
- JDK 17
- Minimum Android version: Android 7.0 (API 24)
