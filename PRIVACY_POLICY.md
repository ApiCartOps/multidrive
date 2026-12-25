# Privacy Policy for MultiDrive

_Last updated: 2026-12-26_

MultiDrive is an Android app that lets you browse and manage files across
several of your own Google Drive accounts, and across your phone's local
storage, from one screen.

## What the app accesses

- **Google Drive data.** When you add a Google account, MultiDrive uses
  Google Sign-In to get an access token for the Drive API, scoped to the
  files and folders you work with in the app (list, open, upload, download,
  rename, move, trash, and search). That token is used only to talk to
  Google's Drive API directly from your device; it is never sent anywhere
  else.
- **Phone storage.** The Phone tab reads and writes files on your device
  only when you open that tab and explicitly grant file access, so you can
  browse, move, and delete local files the same way you do Drive files.
  Nothing on your phone is uploaded to Drive, or anywhere else, unless you
  choose to copy or upload it yourself.
- **App lock.** If you turn on app lock, your PIN/password/pattern (or your
  phone's own screen lock / biometric check) is verified entirely on-device
  by Android's own APIs. MultiDrive never sees or stores your device's
  screen-lock credentials, and any PIN/password/pattern you set for the app
  is stored only on your device.

## What MultiDrive does not do

- MultiDrive has no backend server of its own. There is nothing for us to
  collect: your files, their contents, and your account tokens never pass
  through any server we operate.
- The app includes no analytics, advertising, or crash-reporting SDKs, and
  shares no data with third parties.
- Nothing you do in the app is linked to an identity we hold, because we
  don't hold one.

## Permissions

- **Internet** — to call the Google Drive API and Google Sign-In.
- **All files access (`MANAGE_EXTERNAL_STORAGE`)** — requested only when you
  open the Phone tab, so the file manager can browse, move, and delete files
  anywhere on your device, not just inside the app's own folder.

## Your choices

You can remove a Google account from MultiDrive at any time from the
Accounts screen, which revokes the app's access to that account's Drive
data. You can also revoke MultiDrive's Drive access directly from your
Google Account's security settings at any time.

## Contact

Questions about this policy can be raised as an issue on the project's
GitHub repository.
