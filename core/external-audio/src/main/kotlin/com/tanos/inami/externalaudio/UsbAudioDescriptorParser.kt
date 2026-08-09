package com.tanos.inami.externalaudio

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice

internal object UsbAudioDescriptorParser {
    private const val USB_CLASS_AUDIO = 1
    private const val AUDIO_SUBCLASS_CONTROL = 1
    private const val AUDIO_SUBCLASS_STREAMING = 2
    private const val DESCRIPTOR_TYPE_INTERFACE = 4
    private const val DESCRIPTOR_TYPE_CS_INTERFACE = 0x24
    private const val CS_SUBTYPE_HEADER = 1
    private const val AC_SUBTYPE_INPUT_TERMINAL = 2
    private const val AS_SUBTYPE_GENERAL = 1
    private const val CS_SUBTYPE_FORMAT_TYPE = 2
    private const val FORMAT_TYPE_I = 1
    private const val ENDPOINT_USAGE_SHIFT = 4
    private const val ENDPOINT_USAGE_MASK = 0x3
    private const val ENDPOINT_USAGE_FEEDBACK = 1

    fun parse(device: UsbDevice, rawDescriptors: ByteArray): Result<UsbAudioCapabilities> = runCatching {
        require(rawDescriptors.isNotEmpty())
        val metadata = parseClassSpecificDescriptors(rawDescriptors)
        val controlCount = (0 until device.interfaceCount).count { index ->
            device.getInterface(index).let {
                it.interfaceClass == USB_CLASS_AUDIO && it.interfaceSubclass == AUDIO_SUBCLASS_CONTROL
            }
        }
        val streamingInterfaces = (0 until device.interfaceCount).map { device.getInterface(it) }.filter {
            it.interfaceClass == USB_CLASS_AUDIO && it.interfaceSubclass == AUDIO_SUBCLASS_STREAMING
        }
        require(streamingInterfaces.isNotEmpty())

        val formats = streamingInterfaces.mapNotNull { usbInterface ->
            val endpoint = (0 until usbInterface.endpointCount)
                .map(usbInterface::getEndpoint)
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_OUT
                } ?: return@mapNotNull null
            val feedbackEndpoint = (0 until usbInterface.endpointCount)
                .map(usbInterface::getEndpoint)
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_IN &&
                        ((it.attributes ushr ENDPOINT_USAGE_SHIFT) and ENDPOINT_USAGE_MASK) ==
                        ENDPOINT_USAGE_FEEDBACK
                }
            val parsed = metadata.formats[usbInterface.id to usbInterface.alternateSetting]
                ?: return@mapNotNull null
            UsbAudioFormat(
                interfaceNumber = usbInterface.id,
                alternateSetting = usbInterface.alternateSetting,
                endpointAddress = endpoint.address,
                maximumPacketSize = endpoint.maxPacketSize,
                interval = endpoint.interval,
                channelCount = parsed.channelCount,
                subslotSizeBytes = parsed.subslotSizeBytes,
                bitDepth = parsed.bitDepth,
                sampleRatesHz = parsed.sampleRatesHz,
                usbAudioClassVersion = metadata.usbAudioClassVersion,
                audioControlInterfaceNumber = metadata.audioControlInterfaceNumber,
                clockSourceId = metadata.clockSourceByStreamingInterface[
                    usbInterface.id to usbInterface.alternateSetting
                ],
                endpointAttributes = endpoint.attributes,
                feedbackEndpointAddress = feedbackEndpoint?.address,
                feedbackMaximumPacketSize = feedbackEndpoint?.maxPacketSize ?: 0,
                feedbackInterval = feedbackEndpoint?.interval ?: 0,
            )
        }.sortedWith(compareBy<UsbAudioFormat> { it.channelCount != 2 }.thenByDescending { it.bitDepth })

        require(formats.isNotEmpty())
        UsbAudioCapabilities(
            usbAudioClassVersion = metadata.usbAudioClassVersion,
            formats = formats,
            audioControlInterfaceCount = controlCount,
            audioStreamingInterfaceCount = streamingInterfaces.map { it.id }.distinct().size,
            supportsDirectPcmExperimental = false,
        )
    }

    private fun parseClassSpecificDescriptors(raw: ByteArray): DescriptorMetadata {
        var offset = 0
        var currentInterface: Pair<Int, Int>? = null
        var currentInterfaceSubclass: Int? = null
        var usbAudioClassVersion: Int? = null
        var audioControlInterfaceNumber: Int? = null
        val formats = mutableMapOf<Pair<Int, Int>, ParsedFormat>()
        val terminalClockSources = mutableMapOf<Int, Int>()
        val streamingTerminalLinks = mutableMapOf<Pair<Int, Int>, Int>()
        while (offset + 2 <= raw.size) {
            val length = raw.u8(offset)
            if (length < 2 || offset + length > raw.size) break
            when (raw.u8(offset + 1)) {
                DESCRIPTOR_TYPE_INTERFACE -> if (length >= 9) {
                    val interfaceNumber = raw.u8(offset + 2)
                    currentInterface = interfaceNumber to raw.u8(offset + 3)
                    val interfaceClass = raw.u8(offset + 5)
                    currentInterfaceSubclass = raw.u8(offset + 6).takeIf {
                        interfaceClass == USB_CLASS_AUDIO
                    }
                    if (interfaceClass == USB_CLASS_AUDIO &&
                        currentInterfaceSubclass == AUDIO_SUBCLASS_CONTROL
                    ) {
                        audioControlInterfaceNumber = interfaceNumber
                    }
                }
                DESCRIPTOR_TYPE_CS_INTERFACE -> if (length >= 4) {
                    val subtype = raw.u8(offset + 2)
                    when (currentInterfaceSubclass) {
                        AUDIO_SUBCLASS_CONTROL -> when {
                            subtype == CS_SUBTYPE_HEADER && length >= 5 && usbAudioClassVersion == null ->
                                usbAudioClassVersion = raw.u16le(offset + 3)
                            subtype == AC_SUBTYPE_INPUT_TERMINAL &&
                                usbAudioClassVersion != null &&
                                usbAudioClassVersion >= 0x0200 &&
                                length >= 8 ->
                                terminalClockSources[raw.u8(offset + 3)] = raw.u8(offset + 7)
                        }
                        AUDIO_SUBCLASS_STREAMING -> when {
                            subtype == AS_SUBTYPE_GENERAL && length >= 4 ->
                                currentInterface?.let { streamingTerminalLinks[it] = raw.u8(offset + 3) }
                            subtype == CS_SUBTYPE_FORMAT_TYPE &&
                                raw.u8(offset + 3) == FORMAT_TYPE_I ->
                                currentInterface?.let { key ->
                                    parseFormatTypeI(raw, offset, length)?.let { formats[key] = it }
                                }
                        }
                    }
                }
            }
            offset += length
        }
        val clockSources = streamingTerminalLinks.mapNotNull { (streamingInterface, terminalId) ->
            terminalClockSources[terminalId]?.let { streamingInterface to it }
        }.toMap()
        return DescriptorMetadata(
            usbAudioClassVersion = usbAudioClassVersion,
            formats = formats,
            audioControlInterfaceNumber = audioControlInterfaceNumber,
            clockSourceByStreamingInterface = clockSources,
        )
    }

    private fun parseFormatTypeI(raw: ByteArray, offset: Int, length: Int): ParsedFormat? {
        if (length < 6) return null
        val uac2Shape = length >= 6 && raw.u8(offset + 4) in 1..4 && raw.u8(offset + 5) in 8..32
        if (uac2Shape && length <= 8) {
            return ParsedFormat(
                channelCount = 2,
                subslotSizeBytes = raw.u8(offset + 4),
                bitDepth = raw.u8(offset + 5),
                sampleRatesHz = emptySet(),
            )
        }
        if (length < 8) return null
        val frequencyType = raw.u8(offset + 7)
        val sampleRates = if (frequencyType == 0) {
            emptySet()
        } else {
            buildSet {
                repeat(frequencyType) { index ->
                    val frequencyOffset = offset + 8 + index * 3
                    if (frequencyOffset + 3 <= offset + length) add(raw.u24le(frequencyOffset))
                }
            }
        }
        return ParsedFormat(
            channelCount = raw.u8(offset + 4),
            subslotSizeBytes = raw.u8(offset + 5),
            bitDepth = raw.u8(offset + 6),
            sampleRatesHz = sampleRates,
        )
    }

    private data class DescriptorMetadata(
        val usbAudioClassVersion: Int?,
        val formats: Map<Pair<Int, Int>, ParsedFormat>,
        val audioControlInterfaceNumber: Int?,
        val clockSourceByStreamingInterface: Map<Pair<Int, Int>, Int>,
    )

    private data class ParsedFormat(
        val channelCount: Int,
        val subslotSizeBytes: Int,
        val bitDepth: Int,
        val sampleRatesHz: Set<Int>,
    )

    private fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xff
    private fun ByteArray.u16le(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)
    private fun ByteArray.u24le(offset: Int): Int = u16le(offset) or (u8(offset + 2) shl 16)
}
