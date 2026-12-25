# Play Store listing draft

Copy/paste starting point for the Play Console listing. Edit freely — none of
this is final.

## Graphics

- **App icon (512x512, required):** [`assets/play-store/icon-512.png`](assets/play-store/icon-512.png)
- **Feature graphic (1024x500, required):** [`assets/play-store/feature-graphic.png`](assets/play-store/feature-graphic.png)
- **Phone screenshots (390x780, within Play's 2:1 limit):**
  [`assets/play-store/screenshots/`](assets/play-store/screenshots/) — accounts, files, dashboard,
  side panel, security. [`assets/product-demo.gif`](assets/product-demo.gif) has the full tour if
  you want more; real screenshots from a signed build on a device are fine too.

## App name
MultiDrive

## Short description (max 80 characters)
Browse and manage several Google Drive accounts from one app.
(60 characters)

## Full description (max 4000 characters)

MultiDrive brings all of your Google Drive accounts into one place, so you
never have to sign out of one account to check another.

**See everything at a glance**
A dashboard shows combined storage across every account, a breakdown by file
type, and your most recently changed files — tap any card to jump straight
into that account.

**Work across accounts**
Browse folders, upload, download, rename, create folders, and search, all
within the same screens you'd use for a single account. Move or copy files
between your Google accounts directly, without downloading and re-uploading.

**Bulk actions**
Select multiple files at once to download, move, copy, or delete them
together.

**Your phone, too**
A built-in local file manager lets you browse, move, and delete files on
your phone — and drag them straight into a Drive folder.

**Built for wide screens**
On tablets and foldables, a resizable side panel keeps your accounts and
folders visible while you work.

**Keep it private**
Lock the app with a PIN, password, pattern, or your phone's own screen lock
or fingerprint/face unlock, independent of your Google account sign-in.

MultiDrive talks directly to Google's Drive API from your device. There's no
MultiDrive server in between, no analytics, and no ads — see the privacy
policy for details.

## Category
Productivity

## Tags (optional)
google drive, file manager, multi-account, cloud storage

## Contact details
Developer email: wahyder@gmail.com

## Privacy policy URL
https://multidrive.junkwebhosting.net/privacy

(Hosted on the product page's Vercel deployment, from site/privacy.html —
confirmed live.)

## Data safety form answers

Confirmed from the code: only `INTERNET` and `MANAGE_EXTERNAL_STORAGE` /
`WRITE_EXTERNAL_STORAGE` permissions; the only third-party SDK is
`play-services-auth` (Google Sign-In) — no Firebase, Crashlytics, Analytics,
or ad SDKs. Matches `PRIVACY_POLICY.md`.

- **Does your app collect or share any of the required user data types?**
  No. The app has no backend; Drive API calls and the OAuth token go
  straight from the device to Google's own servers for the user's own
  account, and nothing is transmitted to, or stored by, the developer.
- **Data types:** none to declare (no collection in Play's sense — nothing
  leaves the device to a server the developer controls).
- **Security practices:**
  - Data is encrypted in transit — **Yes** (all API calls are HTTPS).
  - Users can request data deletion — **Not applicable** (no developer-held
    account or data; users revoke Drive access from their Google Account or
    by removing the account in-app).
  - Independent security review — **No**.
- **Committed to Play Families Policy** — No (app isn't targeted at
  children).

## All files access (MANAGE_EXTERNAL_STORAGE) permissions declaration

Required because the manifest declares `MANAGE_EXTERNAL_STORAGE` (confirmed
in `app/src/main/java/app/multidrive/local/PhoneScreen.kt`, which uses
`Environment.isExternalStorageManager()` and launches
`Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION`). This form isn't
available until the developer account is active again — draft answers below
so it's ready to paste in once Play Console access is restored.

- **Core functionality that requires this permission:** File manager.
- **Why the app needs broad/all-files access instead of narrower
  storage APIs (e.g. Storage Access Framework, MediaStore):** MultiDrive's
  local file manager tab lets a user browse, move, rename, and delete files
  anywhere on their device's shared storage, and drag files from local
  storage directly into a Google Drive folder. SAF would require the user to
  pick a folder through a system dialog every time before it could be
  browsed or dragged from, and MediaStore only indexes media files, not
  arbitrary files/folders — neither supports a general-purpose file browser
  that works across the whole device the way a desktop file manager does.
- **Suggested justification narrative for the submission notes field:**
  "MultiDrive includes a built-in file manager for the user's phone storage,
  shown alongside their Google Drive accounts so files can be dragged
  directly between local folders and Drive. This requires browsing and
  managing files anywhere in shared storage, which the Storage Access
  Framework and MediaStore do not support for a general file-browsing UI."
