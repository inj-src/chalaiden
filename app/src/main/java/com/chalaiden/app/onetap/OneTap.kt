package com.chalaiden.app.onetap

import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import com.chalaiden.app.ussd.Provider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * One Tap: the bKash PIN saved on this phone, so a fingerprint can send it instead of typing it.
 *
 * The PIN is encrypted with an AES key in the Android Keystore that only opens right after a strong
 * biometric (a fingerprint, on most phones). Chalaiden never holds the key; it holds only the encrypted
 * PIN, which is useless without it. Adding a fingerprint to the phone destroys the key, so only fingers
 * that were enrolled when the PIN was saved can ever send it.
 *
 * Only for the ways where Chalaiden answers bKash itself (Automatic, Shizuku, root); in Guided mode the
 * user types into bKash's own box.
 */
object OneTap {
    enum class Readiness { Ready, NoneEnrolled, Unavailable }

    /** Where the fingerprint sensor is, so setup can show the right one. Unknown on most phones. */
    enum class Sensor { InDisplay, Side, Back, Unknown }

    private val _saved = Provider.entries.associateWith { MutableStateFlow(false) }
    // One read-only flow per provider, made once: a new one each call restarts collectAsState on every recomposition.
    private val savedFlows = _saved.mapValues { it.value.asStateFlow() }
    fun saved(provider: Provider): StateFlow<Boolean> = savedFlows.getValue(provider)
    val saved: StateFlow<Boolean> get() = saved(Provider.Bkash)

    private val _suspect = Provider.entries.associateWith { MutableStateFlow(false) }
    private val suspectFlows = _suspect.mapValues { it.value.asStateFlow() }

    /**
     * The provider refused the saved PIN on its last use and it hasn't been changed since. The fingerprint is
     * then not offered on the PIN screen: one more wrong PIN brings a lock closer. Saving a PIN, or the
     * provider accepting this one, clears it.
     */
    fun suspect(provider: Provider): StateFlow<Boolean> = suspectFlows.getValue(provider)
    val suspect: StateFlow<Boolean> get() = suspect(Provider.Bkash)

    /** The fingerprint sheet is up; the run cover stays down meanwhile, or it would hide the sheet. */
    val prompting = MutableStateFlow(false)

    /** "Use fingerprint" on the PIN screen: the activity answers with the sheet. */
    val asks = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A line for the PIN screen when the fingerprint didn't work ("Too many tries…"). */
    val pinNotice = MutableStateFlow<String?>(null)

    /** The provider refused the PIN One Tap sent; the result screen asks the user what to do with it. */
    val wrongPin = MutableStateFlow(false)

    /** This run's PIN came from One Tap, so a "wrong PIN" means the saved one is wrong. */
    @Volatile var usedThisRun = false

    fun init(context: Context) {
        val sp = prefs(context)
        val ks = runCatching { keyStore() }.getOrNull()
        Provider.entries.forEach { provider ->
            val k = keys(provider)
            val alias = sp.getString(k.alias, null)
            val isSaved = alias != null && sp.contains(k.pin) && runCatching { ks?.containsAlias(alias) == true }.getOrDefault(false)
            _saved.getValue(provider).value = isSaved
            _suspect.getValue(provider).value = isSaved && sp.getBoolean(k.suspect, false)
        }
    }

    fun readiness(context: Context): Readiness = when (BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG)) {
        BiometricManager.BIOMETRIC_SUCCESS -> Readiness.Ready
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> Readiness.NoneEnrolled
        else -> Readiness.Unavailable
    }

    /**
     * A cipher to lock a new PIN with, under a fresh key. The key in use is left alone until [store]:
     * cancelling "Change saved PIN" halfway keeps the old PIN working. Two names take turns per provider.
     */
    fun encrypter(context: Context, provider: Provider = Provider.Bkash): Cipher {
        val k = keys(provider)
        val ks = keyStore()
        val next = if (prefs(context).getString(k.alias, null) == k.keyA) k.keyB else k.keyA
        if (ks.containsAlias(next)) ks.deleteEntry(next)
        pending[provider] = next
        val spec = KeyGenParameterSpec.Builder(next, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                // Every use needs its own fingerprint, and only a strong biometric counts.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                }
            }
            .build()
        val key = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /** After the fingerprint: [cipher] (from [encrypter]) is unlocked; lock [pin] with it and keep it. */
    fun store(context: Context, cipher: Cipher, pin: String, provider: Provider = Provider.Bkash) {
        val k = keys(provider)
        val sealed = cipher.doFinal(pin.toByteArray())
        val alias = pending[provider] ?: error("No key was made for this PIN")
        val old = prefs(context).getString(k.alias, null)
        prefs(context).edit()
            .putString(k.alias, alias)
            .putString(k.pin, Base64.encodeToString(sealed, Base64.NO_WRAP))
            .putString(k.iv, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
        pending.remove(provider)
        suspect(context, false, provider)
        if (old != null && old != alias) runCatching { keyStore().deleteEntry(old) }
        _saved.getValue(provider).value = true
    }

    /** The key [encrypter] just made per provider, until [store] adopts it. */
    private val pending = mutableMapOf<Provider, String>()

    /**
     * A cipher to open the saved PIN with, for the fingerprint sheet. Null when there is none, or when
     * the phone's fingerprints changed since it was saved: then it's gone for good and is removed.
     */
    fun decrypter(context: Context, provider: Provider = Provider.Bkash): Cipher? {
        val k = keys(provider)
        val iv = prefs(context).getString(k.iv, null) ?: return null
        val alias = prefs(context).getString(k.alias, null) ?: return null
        return try {
            val key = keyStore().getKey(alias, null) as? SecretKey ?: return null.also { forget(context, provider) }
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            forget(context, provider)
            null
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: ProviderException) {
            null
        }
    }

    /** After the fingerprint: the saved PIN, opened with [cipher] (from [decrypter]). */
    fun read(context: Context, cipher: Cipher, provider: Provider = Provider.Bkash): String? = runCatching {
        val k = keys(provider)
        val sealed = Base64.decode(prefs(context).getString(k.pin, null) ?: return null, Base64.NO_WRAP)
        String(cipher.doFinal(sealed))
    }.getOrNull()

    /** Removes the saved PIN and its key for [provider]. */
    fun forget(context: Context, provider: Provider = Provider.Bkash) {
        val k = keys(provider)
        prefs(context).edit().remove(k.pin).remove(k.iv).remove(k.alias).remove(k.suspect).apply()
        listOf(k.keyA, k.keyB).forEach { runCatching { keyStore().deleteEntry(it) } }
        _saved.getValue(provider).value = false
        _suspect.getValue(provider).value = false
    }

    /** Sets [suspect] for [provider]. */
    fun suspect(context: Context, value: Boolean, provider: Provider = Provider.Bkash) {
        val k = keys(provider)
        prefs(context).edit().putBoolean(k.suspect, value).apply()
        _suspect.getValue(provider).value = value
    }

    /**
     * bKash's answer says the PIN was wrong: "The Mobile PIN is invalid." (*247#, 2026-11). Only then
     * is the user asked about the saved PIN; any other refusal ("Insufficient balance") says nothing
     * about it. Looser wordings are matched too, in case bKash rephrases.
     */
    fun isWrongPin(text: String): Boolean = WRONG_PIN.containsMatchIn(text)

    private val WRONG_PIN = Regex("""\bpin\b.{0,20}\b(wrong|invalid|incorrect|mismatch)|\b(wrong|invalid|incorrect)\s+((mobile|menu|account|bkash|nagad)\s+)?pin\b""", RegexOption.IGNORE_CASE)

    /**
     * Best effort: Android has no public way to ask where the sensor is. Phones built on AOSP's config
     * list their in-display or side sensor in framework resources; OPPO, realme and OnePlus name an
     * optical one in a system feature. Their other fingerprint features can't be trusted (a OnePlus with
     * an in-display sensor also lists "back.touch"), so a back sensor is never claimed. Everything else
     * is Unknown, and setup shows each kind.
     */
    fun sensor(context: Context): Sensor {
        val sys = Resources.getSystem()
        fun listed(name: String) = runCatching {
            val id = sys.getIdentifier(name, "array", "android")
            id != 0 && sys.obtainTypedArray(id).let { a -> (a.length() > 0).also { a.recycle() } }
        }.getOrDefault(false)
        if (listed("config_udfps_sensor_props")) return Sensor.InDisplay
        if (listed("config_sfps_sensor_props")) return Sensor.Side
        val features = context.packageManager.systemAvailableFeatures.mapNotNull { it.name?.lowercase() }
        val words = features.filter { "fingerprint" in it }.flatMap { it.split('.', '_') }.toSet()
        if (words.any { it in setOf("optical", "ultrasonic", "udfps", "fod", "underscreen", "indisplay") }) return Sensor.InDisplay
        return Sensor.Unknown
    }

    private data class Keys(val keyA: String, val keyB: String, val alias: String, val pin: String, val iv: String, val suspect: String)

    private fun keys(provider: Provider) = when (provider) {
        Provider.Bkash -> Keys(KEY_A, KEY_B, ALIAS, PIN, IV, SUSPECT)
        Provider.Nagad -> Keys("one_tap_nagad_pin_a", "one_tap_nagad_pin_b", "nagad_alias", "nagad_pin", "nagad_iv", "nagad_suspect")
    }

    private fun keyStore() = KeyStore.getInstance(STORE).apply { load(null) }
    private fun prefs(context: Context) = context.getSharedPreferences("chalaiden_onetap", Context.MODE_PRIVATE)

    private const val STORE = "AndroidKeyStore"
    private const val KEY_A = "one_tap_pin_a"
    private const val KEY_B = "one_tap_pin_b"
    private const val ALIAS = "alias"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PIN = "pin"
    private const val IV = "iv"
    private const val SUSPECT = "suspect"
}
