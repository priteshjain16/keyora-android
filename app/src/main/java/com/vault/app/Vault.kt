package com.vault.app

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.util.UUID
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*

data class Field(val label: String, val value: String = "", val secret: Boolean = false)
data class Item(val id: String, val type: String, val title: String, val folder: String, val fields: List<Field>, val fav: Boolean = false, val files: List<Att> = emptyList(), val deletedAt: Long = 0)
data class Att(val id: String, val name: String, val type: String)
data class Data(val folders: List<String>, val items: List<Item>, val bin: List<Item> = emptyList(),
    val pins: Set<String> = emptySet(), val locks: Map<String, String> = emptyMap(),
    val gone: Map<String, Long> = emptyMap(), val settings: String = "")

class Vault(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("v", 0)
    private val file = AtomicFile(File(ctx.filesDir, "vault.bin"))
    private val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private var key: SecretKey? = null
    private val fast = 60_000
    private val dir = File(ctx.filesDir, "att").apply { mkdirs() }
    private val snapshot = File(ctx.filesDir, "snapshot.kyr")

    val isSetUp get() = prefs.contains("pin")
    val hasFinger get() = prefs.contains("bio")

    private fun cipher(mode: Int, k: SecretKey, iv: ByteArray? = null) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        if (iv == null) init(mode, k) else init(mode, k, GCMParameterSpec(128, iv))
    }
    private fun seal(k: SecretKey, b: ByteArray) = cipher(Cipher.ENCRYPT_MODE, k).let { it.iv + it.doFinal(b) }
    private fun open(k: SecretKey, b: ByteArray) = cipher(Cipher.DECRYPT_MODE, k, b.copyOf(12)).doFinal(b, 12, b.size - 12)

    // Keys held in Android Keystore (cannot be exported)
    private fun hwKey(alias: String, bio: Boolean): SecretKey {
        (ks.getKey(alias, null) as SecretKey?)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256)
            .setUserAuthenticationRequired(bio).setInvalidatedByBiometricEnrollment(bio).build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").run { init(spec); generateKey() }
    }
    private fun pinKey(pin: String, salt: ByteArray, rounds: Int = 310_000) = SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, rounds, 256)).encoded, "AES")

    private fun put(n: String, b: ByteArray) = prefs.edit().putString(n, Base64.encodeToString(b, Base64.NO_WRAP)).apply()
    private fun get(n: String) = Base64.decode(prefs.getString(n, "")!!, Base64.NO_WRAP)

    fun setup(pin: String) {
        val dek = KeyGenerator.getInstance("AES").run { init(256); generateKey() }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        key = dek
        save(Data(listOf("General", "Personal", "Work", "Banking"), emptyList()))
        put("salt", salt)
        prefs.edit().putInt("rounds", fast).apply()
        put("pin", seal(hwKey("pin", false), seal(pinKey(pin, salt, fast), dek.encoded)))
    }

    fun waitSeconds() = ((prefs.getLong("until", 0) - System.currentTimeMillis()) / 1000).coerceAtLeast(0)

    fun unlock(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val fails = prefs.getInt("fails", 0) + 1
        val until = if (fails >= 5) System.currentTimeMillis() + 30_000L * (1 shl minOf(fails - 5, 7)) else 0L
        prefs.edit().putInt("fails", fails).putLong("until", until).commit()
        return try {
            val rounds = prefs.getInt("rounds", 310_000)
            val dek = open(pinKey(pin, get("salt"), rounds), open(hwKey("pin", false), get("pin")))
            key = SecretKeySpec(dek, "AES")
            if (rounds != fast) {
                val blob = seal(hwKey("pin", false), seal(pinKey(pin, get("salt"), fast), dek))
                prefs.edit().putString("pin", Base64.encodeToString(blob, Base64.NO_WRAP)).putInt("rounds", fast).commit()
            }
            prefs.edit().remove("fails").remove("until").apply()
            true
        } catch (e: AEADBadTagException) { false }
    }

    // Folder passwords are stored only as salted hashes
    private fun hash(pw: String, salt: ByteArray) = Base64.encodeToString(pinKey(pw, salt, fast).encoded, Base64.NO_WRAP)
    fun makeLock(pw: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(salt, Base64.NO_WRAP) + ":" + hash(pw, salt)
    }
    fun checkLock(pw: String, lock: String) =
        pw.isNotEmpty() && hash(pw, Base64.decode(lock.substringBefore(':'), Base64.NO_WRAP)) == lock.substringAfter(':')

    fun changePin(old: String, new: String): Boolean {
        if (!unlock(old)) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val blob = seal(hwKey("pin", false), seal(pinKey(new, salt, fast), key!!.encoded))
        prefs.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin", Base64.encodeToString(blob, Base64.NO_WRAP)).putInt("rounds", fast).commit()
        return true
    }

    fun fingerCipher(enable: Boolean): Cipher =
        if (enable) { ks.deleteEntry("bio"); cipher(Cipher.ENCRYPT_MODE, hwKey("bio", true)) }
        else cipher(Cipher.DECRYPT_MODE, hwKey("bio", true), get("bio").copyOf(12))

    fun fingerDone(c: Cipher, enable: Boolean) {
        if (enable) put("bio", c.iv + c.doFinal(key!!.encoded))
        else get("bio").let { key = SecretKeySpec(c.doFinal(it, 12, it.size - 12), "AES") }
    }
    fun disableFinger() { prefs.edit().remove("bio").apply(); ks.deleteEntry("bio") }
    fun lock() { key = null }

    // Reports where this phone really keeps the Keystore key
    fun hardwareLevel(): String = runCatching {
        val k = ks.getKey("pin", null) as SecretKey
        val info = SecretKeyFactory.getInstance(k.algorithm, "AndroidKeyStore")
            .getKeySpec(k, android.security.keystore.KeyInfo::class.java) as android.security.keystore.KeyInfo
        if (android.os.Build.VERSION.SDK_INT >= 31) when (info.securityLevel) {
            KeyProperties.SECURITY_LEVEL_STRONGBOX -> "StrongBox security chip"
            KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "Hardware (TEE)"
            KeyProperties.SECURITY_LEVEL_SOFTWARE -> "Software only"
            else -> "Secure level not specified"
        } else if (info.isInsideSecureHardware) "Hardware-backed" else "Software only"
    }.getOrDefault("Could not check")

    // .kyr v2: "KEYORA", version, salt, then separately encrypted records (data, then each attachment)
    private val magic = "KEYORA".toByteArray()
    // Version byte: 2 = password protected, 3 = not encrypted, 1 = old protected format
    private fun writeBackup(all: Data, target: File, k: SecretKey?, salt: ByteArray, dek: SecretKey) {
        val d = all.copy(bin = emptyList(), gone = emptyMap())
        DataOutputStream(target.outputStream().buffered()).use { out ->
            out.write(magic)
            out.write(if (k == null) 3 else 2)
            if (k != null) out.write(salt)
            fun record(b: ByteArray) { val s = if (k == null) b else seal(k, b); out.writeInt(s.size); out.write(s) }
            record(toJson(d).toByteArray())
            d.items.flatMap { it.files }.forEach { record(it.id.toByteArray() + open(dek, path(it.id).readBytes())) }
        }
    }
    fun exportBackup(all: Data, password: String?, target: File) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        writeBackup(all, target, password?.let { pinKey(it, salt, 600_000) }, salt, key!!)
    }
    fun backupKind(source: File): Int = runCatching {
        DataInputStream(source.inputStream()).use {
            val head = ByteArray(7)
            it.readFully(head)
            if (head.copyOf(6).contentEquals(magic)) head[6].toInt() else 0
        }
    }.getOrDefault(0)
    fun readBackup(source: File, password: String): Data = DataInputStream(source.inputStream().buffered()).use { input ->
        val head = ByteArray(7).also { input.readFully(it) }
        require(head.copyOf(6).contentEquals(magic))
        val version = head[6].toInt()
        val k = if (version == 3) null else pinKey(password, ByteArray(16).also { input.readFully(it) }, 600_000)
        if (version == 1) return@use fromJson(String(open(k!!, input.readBytes())))
        fun record(): ByteArray {
            val n = input.readInt()
            require(n in 1..50_000_000)
            val b = ByteArray(n).also { input.readFully(it) }
            return if (k == null) b else open(k, b)
        }
        val d = fromJson(String(record()))
        repeat(d.items.sumOf { it.files.size }) { val r = record(); writeFile(String(r, 0, 36), r.copyOfRange(36, r.size)) }
        d
    }

    // Automatic backup: an encrypted snapshot is refreshed while unlocked, and the
    // scheduled task only copies it out, so it never needs the PIN or the vault key.
    val autoPlain get() = prefs.getBoolean("autoplain", false)
    private fun autoKey() = SecretKeySpec(open(hwKey("pin", false), get("autokey")), "AES")

    fun enableAuto(password: String?) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val k = if (password == null) KeyGenerator.getInstance("AES").run { init(256); generateKey() }
            else pinKey(password, salt, 600_000)
        synchronized(snapshot) {
            snapshot.delete()
            put("autosalt", salt)
            put("autokey", seal(hwKey("pin", false), k.encoded))
            prefs.edit().putBoolean("autoplain", password == null).putBoolean("dirty", true).commit()
        }
    }
    fun disableAuto() {
        prefs.edit().remove("autokey").remove("autosalt").remove("autoplain").apply()
        snapshot.delete()
    }
    fun refreshSnapshot(settings: String) {
        val dek = key ?: return
        if (!prefs.contains("autokey")) return
        thread {
            synchronized(snapshot) {
                if (prefs.getBoolean("dirty", true) || !snapshot.exists()) runCatching {
                    prefs.edit().putBoolean("dirty", false).apply()
                    val d = fromJson(String(open(dek, file.readFully())))
                    val temp = File(snapshot.path + ".tmp")
                    writeBackup(d.copy(settings = settings), temp, autoKey(), get("autosalt"), dek)
                    check(temp.renameTo(snapshot))
                }.onFailure { prefs.edit().putBoolean("dirty", true).apply() }
            }
        }
    }
    fun publishSnapshot(context: Context): Boolean = synchronized(snapshot) {
        if (!snapshot.exists() || Build.VERSION.SDK_INT < 29) return@synchronized false
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())
        val values = ContentValues().apply {
            put("_display_name", "Keyora-auto-$stamp.kyr")
            put("mime_type", "application/octet-stream")
            put("relative_path", "Download/Keyora")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return@synchronized false
        context.contentResolver.openOutputStream(uri)!!.use { out ->
            if (!autoPlain) snapshot.inputStream().use { it.copyTo(out) }
            else DataInputStream(snapshot.inputStream().buffered()).use { input ->
                input.readFully(ByteArray(23))
                val k = autoKey()
                val plain = DataOutputStream(out)
                plain.write(magic)
                plain.write(3)
                while (input.available() > 0) {
                    val sealed = ByteArray(input.readInt()).also { input.readFully(it) }
                    val b = open(k, sealed)
                    plain.writeInt(b.size)
                    plain.write(b)
                }
                plain.flush()
            }
        }
        true
    }

    private fun path(id: String) = File(dir, UUID.fromString(id).toString())
    fun writeFile(id: String, b: ByteArray) = path(id).writeBytes(seal(key!!, b))
    fun fileSize(id: String) = maxOf(0L, path(id).length() - 28)
    fun readFile(id: String) = open(key!!, path(id).readBytes())

    private fun toJson(d: Data): String {
        val items = (d.items + d.bin).map { i ->
            JSONObject().put("id", i.id).put("type", i.type).put("title", i.title).put("folder", i.folder).put("fav", i.fav).put("del", i.deletedAt).put("files", JSONArray(i.files.map { JSONObject().put("i", it.id).put("n", it.name).put("t", it.type) }))
                .put("fields", JSONArray(i.fields.map { JSONObject().put("l", it.label).put("v", it.value).put("s", it.secret) }))
        }
        return JSONObject().put("folders", JSONArray(d.folders)).put("items", JSONArray(items))
            .put("pins", JSONArray(d.pins)).put("locks", JSONObject(d.locks)).put("gone", JSONObject(d.gone)).put("settings", d.settings).toString()
    }

    fun save(d: Data) {
        val bytes = seal(key!!, toJson(d).toByteArray())
        val out = file.startWrite()
        try { out.write(bytes); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
        val keep = (d.items + d.bin).flatMap { i -> i.files.map { it.id } }.toSet()
        dir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
        prefs.edit().putBoolean("dirty", true).apply()
    }

    fun load(): Data {
        val d = fromJson(String(open(key!!, file.readFully())))
        val limit = System.currentTimeMillis() - 30L * 86_400_000
        val kept = d.bin.filter { it.deletedAt > limit }
        val gone = d.gone.filterValues { it > limit }
        return if (kept.size == d.bin.size && gone.size == d.gone.size) d else d.copy(bin = kept, gone = gone).also { save(it) }
    }

    private fun fromJson(text: String): Data {
        val j = JSONObject(text)
        fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
        val f = j.getJSONArray("folders")
        val all = j.getJSONArray("items").objects().map { i ->
            Item(i.getString("id"), i.getString("type"), i.getString("title"), i.getString("folder"),
                i.getJSONArray("fields").objects().map { Field(it.getString("l"), it.getString("v"), it.getBoolean("s")) }, i.optBoolean("fav"),
                i.optJSONArray("files")?.objects()?.map { Att(it.getString("i"), it.getString("n"), it.getString("t")) } ?: emptyList(), i.optLong("del"))
        }
        val (bin, items) = all.partition { it.deletedAt > 0 }
        val p = j.optJSONArray("pins") ?: JSONArray()
        val l = j.optJSONObject("locks") ?: JSONObject()
        val g = j.optJSONObject("gone") ?: JSONObject()
        return Data((0 until f.length()).map { f.getString(it) }, items, bin, (0 until p.length()).map { p.getString(it) }.toSet(),
            l.keys().asSequence().associateWith { l.getString(it) }, g.keys().asSequence().associateWith { g.getLong(it) }, j.optString("settings"))
    }
}
