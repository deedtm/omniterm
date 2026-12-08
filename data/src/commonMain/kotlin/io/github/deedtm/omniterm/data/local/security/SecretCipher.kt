package io.github.deedtm.omniterm.data.local.security

interface SecretCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String
    fun delete(cipherText: String) {}
}
