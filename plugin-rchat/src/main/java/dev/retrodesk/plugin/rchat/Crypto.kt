package dev.retrodesk.plugin.rchat

import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Same scheme as the web version of RChat, so the two can share a room. */
object Crypto {
    private val rnd = SecureRandom()

    fun topic(room: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest("rchat-topic:${room.lowercase()}".toByteArray())
        return "rchat-" + h.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun key(room: String, pass: String): SecretKeySpec {
        val spec = PBEKeySpec(pass.toCharArray(), "rchat:${room.lowercase()}".toByteArray(), 150000, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    /** [re] and [emoji] mark a reaction; [text] then says the same for versions that don't know reactions. */
    fun seal(key: SecretKeySpec, id: String, nick: String, text: String, re: String = "", emoji: String = ""): String {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val body = JSONObject().put("id", id).put("n", nick).put("t", System.currentTimeMillis()).put("m", text)
        if (re.isNotEmpty()) body.put("re", re).put("e", emoji)
        return Base64.encodeToString(iv + c.doFinal(body.toString().toByteArray()), Base64.NO_WRAP)
    }

    class Msg(val id: String, val nick: String, val time: Long, val text: String, val re: String, val emoji: String)

    fun open(key: SecretKeySpec, data: String): Msg? = try {
        val raw = Base64.decode(data.trim(), Base64.DEFAULT)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw, 0, 12))
        val o = JSONObject(String(c.doFinal(raw, 12, raw.size - 12)))
        Msg(o.getString("id"), o.optString("n", "?").take(24), o.optLong("t", System.currentTimeMillis()), o.getString("m").take(2000), o.optString("re"), o.optString("e").take(12))
    } catch (e: Exception) { null }
}
