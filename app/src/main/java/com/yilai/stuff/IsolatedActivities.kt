package com.yilai.stuff

import android.os.Bundle

/** Launcher entry point running in `:boot` (Preboot + loginwindow). */
class StuffLauncherActivity : com.yilai.minios.boot.StuffBootActivity()

/** Active user session shell running in the main process (`gui/<uid>`). */
class StuffShellActivity : com.yilai.minios.MainActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (isFinishing || com.yilai.stuff.core.StuffBootGate.recoveryOnly(this)) return
        BetaChannelPrompt.maybeShow(this)
        ManualNudge.scheduleFirstRun(this)
    }
}

class SettingsIsolatedActivity : com.yilai.minios.StuffSettingsActivity()

class ShallowFindIsolatedActivity : com.yilai.ai.MainActivity()
class CalculatorIsolatedActivity : com.eli.calculator.MainActivity()
class ClockIsolatedActivity : com.eli.clock.MainActivity()
class FilesIsolatedActivity : com.eli.files.MainActivity()
class LearnIsolatedActivity : com.eli.learn.MainActivity()
class PaoIsolatedActivity : com.yilai.pao.MainActivity()
class CameraIsolatedActivity : com.eli.camera.MainActivity()
class PhotosIsolatedActivity : com.eli.photos.MainActivity()
class LanIsolatedActivity : com.eli.lan.MainActivity()
class TowerDefenseIsolatedActivity : com.eli.towerdefense.MainActivity()
class ParticlesIsolatedActivity : com.eli.cpp.MainActivity()
class ScreenTimeIsolatedActivity : com.eli.screentime.MainActivity()
class KeyboardIsolatedActivity : com.eli.thekeyboard.MainActivity()
class AppStoreIsolatedActivity : com.eli.appstore.MainActivity()
class Che1IsolatedActivity : com.eli.che1.MainActivity()
class SmsIsolatedActivity : com.eli.sms.MainActivity()

class SideloadHostActivity0 : com.yilai.minios.sideload.SideloadHostActivity()
class SideloadHostActivity1 : com.yilai.minios.sideload.SideloadHostActivity()
class SideloadHostActivity2 : com.yilai.minios.sideload.SideloadHostActivity()
class SideloadHostActivity3 : com.yilai.minios.sideload.SideloadHostActivity()
class NotesIsolatedActivity : com.eli.notes.MainActivity()
class LockIsolatedActivity : com.yilai.lock.MainActivity()
class MusicIsolatedActivity : com.eli.music.MainActivity()
class PhoneIsolatedActivity : com.eli.phone.MainActivity()
class CalendarIsolatedActivity : com.eli.calendar.MainActivity()
class RecorderIsolatedActivity : com.eli.recorder.MainActivity()
class WeatherIsolatedActivity : com.eli.weather.MainActivity()
class PasswordsIsolatedActivity : com.eli.passwords.MainActivity()
class AuthenticatorIsolatedActivity : com.eli.authenticator.MainActivity()
class EmailIsolatedActivity : com.eli.email.MainActivity()
class MapsIsolatedActivity : com.eli.maps.MainActivity()
class TranslateIsolatedActivity : com.eli.translate.MainActivity()
class FeedbackIsolatedActivity : com.eli.feedback.MainActivity()
