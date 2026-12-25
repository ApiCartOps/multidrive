package app.multidrive

import android.app.Application
import app.multidrive.auth.AccountStore
import app.multidrive.auth.DriveAuth
import app.multidrive.drive.DriveApi

class MultiDriveApp : Application() {
    val accounts by lazy { AccountStore(this) }
    val auth by lazy { DriveAuth(this) }
    val drive by lazy { DriveApi(auth) }
}
