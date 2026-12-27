package com.xingheyuzhuan.shiguangschedule.tool

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CValue
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.Pinned
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pin
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import org.koin.core.annotation.Single
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_AbortSession
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_FinishSession
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_GenerateKeyItem
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_InitSession
import platform.UniversalKeystoreKit.HuksKeyApi.OH_Huks_IsKeyItemExist
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_AddParams
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_BuildParamSet
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_FreeParamSet
import platform.UniversalKeystoreKit.HuksParamSetApi.OH_Huks_InitParamSet
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_AES_KEY_SIZE_256
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_ALG_AES
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_AE_NONCE_LEN
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_AE_TAG_LEN
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_KEY_PURPOSE_DECRYPT
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_KEY_PURPOSE_ENCRYPT
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_MODE_GCM
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_PADDING_NONE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_SUCCESS
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_AE_TAG
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_ALGORITHM
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_BLOCK_MODE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_KEY_SIZE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_NONCE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_PADDING
import platform.UniversalKeystoreKit.HuksTypeApi.OH_HUKS_TAG_PURPOSE
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_Tag
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_Blob
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_Param
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_ParamSet
import platform.UniversalKeystoreKit.HuksTypeApi.OH_Huks_Result

private sealed interface HuksParam {
    val tag: OH_Huks_Tag
    data class Uint(override val tag: OH_Huks_Tag, val value: UInt) : HuksParam
    class Bytes(override val tag: OH_Huks_Tag, val value: ByteArray) : HuksParam
}

private val HUKS_SUCCESS: Int = OH_HUKS_SUCCESS.toInt()

private fun CValue<OH_Huks_Result>.isSuccess(): Boolean = useContents { errorCode == HUKS_SUCCESS }

@OptIn(ExperimentalForeignApi::class)
@Single
actual class SecureCrypto actual constructor() {

    private val alias = "ShiguangApiCryptoKeyAlias"

    private val commonParams = listOf(
        HuksParam.Uint(OH_HUKS_TAG_ALGORITHM, OH_HUKS_ALG_AES),
        HuksParam.Uint(OH_HUKS_TAG_KEY_SIZE, OH_HUKS_AES_KEY_SIZE_256),
        HuksParam.Uint(OH_HUKS_TAG_PADDING, OH_HUKS_PADDING_NONE),
        HuksParam.Uint(OH_HUKS_TAG_BLOCK_MODE, OH_HUKS_MODE_GCM),
    )

    actual fun encrypt(data: String): CryptoResult? {
        return try {
            memScoped {
                val aliasBytes = alias.encodeToByteArray()
                val aliasPin = aliasBytes.pin()
                try {
                    val aliasBlob = alloc<OH_Huks_Blob>()
                    aliasBlob.size = aliasBytes.size.toUInt()
                    aliasBlob.data = aliasPin.addressOf(0).reinterpret()
                    ensureKey(aliasBlob)

                    val params = commonParams + HuksParam.Uint(
                        OH_HUKS_TAG_PURPOSE,
                        OH_HUKS_KEY_PURPOSE_ENCRYPT,
                    )
                    val output = runSession(aliasBlob, params, data.encodeToByteArray())
                        ?: return@memScoped null
                    if (output.size < TAG_LENGTH + NONCE_LENGTH) return@memScoped null

                    // 未指定 NONCE 时 HUKS 返回：密文 + AEAD(16) + NONCE(12)
                    val cipherWithTag = output.copyOfRange(0, output.size - NONCE_LENGTH)
                    val iv = output.copyOfRange(output.size - NONCE_LENGTH, output.size)
                    CryptoResult(
                        encryptedData = cipherWithTag.toByteString().base64(),
                        iv = iv.toByteString().base64(),
                    )
                } finally {
                    aliasPin.unpin()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    actual fun decrypt(encryptedData: String, ivString: String): String? {
        if (encryptedData.isEmpty() || ivString.isEmpty()) return null
        return try {
            val cipherWithTag = encryptedData.decodeBase64()?.toByteArray() ?: return null
            val iv = ivString.decodeBase64()?.toByteArray() ?: return null
            if (cipherWithTag.size <= TAG_LENGTH || iv.size != NONCE_LENGTH) return null

            val cipher = cipherWithTag.copyOfRange(0, cipherWithTag.size - TAG_LENGTH)
            val tag = cipherWithTag.copyOfRange(cipherWithTag.size - TAG_LENGTH, cipherWithTag.size)
            val params = commonParams +
                HuksParam.Uint(OH_HUKS_TAG_PURPOSE, OH_HUKS_KEY_PURPOSE_DECRYPT) +
                HuksParam.Bytes(OH_HUKS_TAG_NONCE, iv) +
                HuksParam.Bytes(OH_HUKS_TAG_AE_TAG, tag)

            val plain = memScoped {
                val aliasBytes = alias.encodeToByteArray()
                val aliasPin = aliasBytes.pin()
                try {
                    val aliasBlob = alloc<OH_Huks_Blob>().apply {
                        size = aliasBytes.size.toUInt()
                        data = aliasPin.addressOf(0).reinterpret()
                    }
                    runSession(aliasBlob, params, cipher)
                } finally {
                    aliasPin.unpin()
                }
            } ?: return null

            plain.decodeToString().replace("\u0000", "").trim()
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureKey(aliasBlob: OH_Huks_Blob) {
        if (OH_Huks_IsKeyItemExist(aliasBlob.ptr, null).isSuccess()) return
        val genParams = commonParams + HuksParam.Uint(
            OH_HUKS_TAG_PURPOSE,
            OH_HUKS_KEY_PURPOSE_ENCRYPT or OH_HUKS_KEY_PURPOSE_DECRYPT,
        )
        buildParamSet(genParams)?.let { paramSet ->
            try {
                OH_Huks_GenerateKeyItem(aliasBlob.ptr, paramSet, null)
            } finally {
                freeParamSet(paramSet)
            }
        }
    }

    private fun runSession(
        aliasBlob: OH_Huks_Blob,
        defs: List<HuksParam>,
        input: ByteArray,
    ): ByteArray? = memScoped {
        val paramSet = buildParamSet(defs) ?: return@memScoped null
        val handleBuffer = allocArray<UByteVar>(8)
        val handle = alloc<OH_Huks_Blob>().apply {
            size = 8u
            data = handleBuffer
        }
        if (!OH_Huks_InitSession(aliasBlob.ptr, paramSet, handle.ptr, null).isSuccess()) {
            freeParamSet(paramSet)
            return@memScoped null
        }
        var sessionFinished = false
        try {
            val capacity = input.size + 64
            val outBuffer = allocArray<UByteVar>(capacity)
            val outBlob = alloc<OH_Huks_Blob>().apply {
                size = capacity.toUInt()
                data = outBuffer
            }
            val inputPin = input.pin()
            try {
                val inBlob = alloc<OH_Huks_Blob>().apply {
                    size = input.size.toUInt()
                    data = inputPin.addressOf(0).reinterpret()
                }
                val finish = OH_Huks_FinishSession(handle.ptr, paramSet, inBlob.ptr, outBlob.ptr)
                sessionFinished = true
                if (!finish.isSuccess()) null
                else outBuffer.reinterpret<ByteVar>().readBytes(outBlob.size.toInt())
            } finally {
                inputPin.unpin()
            }
        } finally {
            if (!sessionFinished) OH_Huks_AbortSession(handle.ptr, null)
            freeParamSet(paramSet)
        }
    }

    private fun buildParamSet(defs: List<HuksParam>): CPointer<OH_Huks_ParamSet>? = memScoped {
        val out = alloc<CPointerVar<OH_Huks_ParamSet>>()
        if (!OH_Huks_InitParamSet(out.ptr).isSuccess()) return@memScoped null

        val params = allocArray<OH_Huks_Param>(defs.size)
        val pins = mutableListOf<Pinned<ByteArray>>()
        defs.forEachIndexed { index, def ->
            params[index].tag = def.tag
            when (def) {
                is HuksParam.Uint -> {
                    params[index].uint32Param = def.value
                }
                is HuksParam.Bytes -> {
                    val pinned = def.value.pin()
                    pins.add(pinned)
                    params[index].blob.size = def.value.size.toUInt()
                    params[index].blob.data = pinned.addressOf(0).reinterpret()
                }
            }
        }
        val ok = OH_Huks_AddParams(out.value, params, defs.size.toUInt()).isSuccess() &&
            OH_Huks_BuildParamSet(out.ptr).isSuccess()
        pins.forEach { it.unpin() }
        if (ok) out.value else {
            out.value?.let { freeParamSet(it) }
            null
        }
    }

    private fun freeParamSet(paramSet: CPointer<OH_Huks_ParamSet>) = memScoped {
        val ref = alloc<CPointerVar<OH_Huks_ParamSet>>()
        ref.value = paramSet
        OH_Huks_FreeParamSet(ref.ptr)
    }

    private companion object {
        val TAG_LENGTH: Int = OH_HUKS_AE_TAG_LEN
        val NONCE_LENGTH: Int = OH_HUKS_AE_NONCE_LEN
    }
}
