# Tplayer
Android music player: Audius catalogue (trending, search, download), phone music, equalizer, bass boost.

## Build the APK with GitHub (no Android Studio)
1. Unzip on your PC.
2. On github.com create a new repository.
3. Click "uploading an existing file", drag in EVERYTHING inside the Tplayer folder (including .github), then Commit.
4. Open the Actions tab and wait for "Build APK" to show a green tick (a few minutes).
5. Open that run, download "Tplayer-apk" under Artifacts, unzip, copy app-debug.apk to your phone and install.

If Actions shows nothing, the .github folder did not upload: use Add file > Create new file, name it
.github/workflows/build.yml and paste the contents of that file.

app/debug.keystore is a throwaway signing key for personal builds. Do not use it to publish the app.
