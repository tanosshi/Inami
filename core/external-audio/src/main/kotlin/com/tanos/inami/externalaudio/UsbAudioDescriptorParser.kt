package com.tanos.inami.externalaudio

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice

internal object UsbAudioDescriptorParser {
    private const val USB_CLASS_AUDIO = 1
    private const val AUDIO_SUBCLASS_CONTROL = 1
    private const val AUDIO_SUBCLASS_STREAMING = 2
    private const val DESCRIPTOR_TYPE_INTERFACE = 4
    private const val DESCRIPTOR_TYPE_CS_INTERFACE = 0x24
    private const val AC_HEADER = 0x01
    private const val AC_INPUT_TERMINAL = 0x02
    private const val AC_CLOCK_SELECTOR = 0x0B
    private const val AC_CLOCK_MULTIPLIER = 0x0C
    private const val AS_GENERAL = 0x01
    private const val AS_FORMAT_TYPE = 0x02
    private const val FORMAT_TYPE_I = 1
    private const val UAC2 = 0x0200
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
            val endpoints = (0 until usbInterface.endpointCount).map(usbInterface::getEndpoint)
            val endpoint = endpoints.firstOrNull {
                it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC && it.direction == UsbConstants.USB_DIR_OUT
            } ?: return@mapNotNull null
            val feedbackEndpoint = endpoints.firstOrNull {
                it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                    it.direction == UsbConstants.USB_DIR_IN &&
                    ((it.attributes ushr ENDPOINT_USAGE_SHIFT) and ENDPOINT_USAGE_MASK) == ENDPOINT_USAGE_FEEDBACK
            }
            val key = usbInterface.id to usbInterface.alternateSetting
            val parsed = metadata.formats[key] ?: return@mapNotNull null
            val clockEntity = metadata.terminalLinks[key]?.let(metadata.terminalClockEntities::get)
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
                clockPaths = clockEntity?.let { metadata.clockGraph.paths(it) }.orEmpty(),
                continuousRateRange = parsed.continuousRange,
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
        var currentSubclass: Int? = null
        var classVersion: Int? = null
        var controlInterface: Int? = null
        val formats = mutableMapOf<Pair<Int, Int>, ParsedFormat>()
        val channelsByInterface = mutableMapOf<Pair<Int, Int>, Int>()
        val terminalClockEntities = mutableMapOf<Int, Int>()
        val terminalLinks = mutableMapOf<Pair<Int, Int>, Int>()
        val clockGraph = ClockGraph()
        while (offset + 2 <= raw.size) {
            val length = raw.u8(offset)
            if (length < 2 || offset + length > raw.size) break
            when (raw.u8(offset + 1)) {
                DESCRIPTOR_TYPE_INTERFACE -> if (length >= 9) {
                    val interfaceNumber = raw.u8(offset + 2)
                    currentInterface = interfaceNumber to raw.u8(offset + 3)
                    val interfaceClass = raw.u8(offset + 5)
                    currentSubclass = raw.u8(offset + 6).takeIf { interfaceClass == USB_CLASS_AUDIO }
                    if (currentSubclass == AUDIO_SUBCLASS_CONTROL && controlInterface == null) {
                        controlInterface = interfaceNumber
                    }
                }
                DESCRIPTOR_TYPE_CS_INTERFACE -> if (length >= 4) {
                    val subtype = raw.u8(offset + 2)
                    val uac2 = (classVersion ?: 0) >= UAC2
                    when (currentSubclass) {
                        AUDIO_SUBCLASS_CONTROL -> when (subtype) {
                            AC_HEADER -> if (length >= 5 && classVersion == null) classVersion = raw.u16le(offset + 3)
                            AC_INPUT_TERMINAL -> if (uac2 && length >= 8) {
                                terminalClockEntities[raw.u8(offset + 3)] = raw.u8(offset + 7)
                            }
                            AC_CLOCK_SELECTOR -> if (uac2 && length >= 5) {
                                val pins = raw.u8(offset + 4)
                                clockGraph.selectors[raw.u8(offset + 3)] = (0 until pins)
                                    .filter { offset + 5 + it < offset + length }
                                    .map { raw.u8(offset + 5 + it) }
                            }
                            AC_CLOCK_MULTIPLIER -> if (uac2 && length >= 5) {
                                clockGraph.multipliers[raw.u8(offset + 3)] = raw.u8(offset + 4)
                            }
                        }
                        AUDIO_SUBCLASS_STREAMING -> {
                            val key = currentInterface
                            when {
                                key == null -> Unit
                                subtype == AS_GENERAL -> {
                                    terminalLinks[key] = raw.u8(offset + 3)
                                    if (uac2 && length >= 11) channelsByInterface[key] = raw.u8(offset + 10)
                                }
                                subtype == AS_FORMAT_TYPE && raw.u8(offset + 3) == FORMAT_TYPE_I -> {
                                    val parsed = if (uac2) {
                                        parseUac2FormatTypeI(raw, offset, length, channelsByInterface[key] ?: 2)
                                    } else {
                                        parseUac1FormatTypeI(raw, offset, length)
                                    }
                                    parsed?.let { formats[key] = it }
                                }
                            }
                        }
                    }
                }
            }
            offset += length
        }
        return DescriptorMetadata(
            usbAudioClassVersion = classVersion,
            formats = formats,
            audioControlInterfaceNumber = controlInterface,
            terminalClockEntities = terminalClockEntities,
            terminalLinks = terminalLinks,
            clockGraph = clockGraph,
        )
    }

    private fun parseUac2FormatTypeI(raw: ByteArray, offset: Int, length: Int, channels: Int): ParsedFormat? {
        if (length < 6) return null
        val subslot = raw.u8(offset + 4)
        val bits = raw.u8(offset + 5)
        if (subslot !in 2..4 || bits !in 16..subslot * 8) return null
        return ParsedFormat(channels.coerceAtLeast(1), subslot, bits, emptySet(), null)
    }

    private fun parseUac1FormatTypeI(raw: ByteArray, offset: Int, length: Int): ParsedFormat? {
        if (length < 8) return null
        val subslot = raw.u8(offset + 5)
        val bits = raw.u8(offset + 6)
        if (subslot !in 2..4 || bits !in 16..subslot * 8) return null
        val frequencyType = raw.u8(offset + 7)
        var continuous: IntRange? = null
        val rates = if (frequencyType == 0) {
            if (length >= 14) continuous = raw.u24le(offset + 8)..raw.u24le(offset + 11)
            emptySet()
        } else {
            buildSet {
                repeat(frequencyType) { index ->
                    val frequencyOffset = offset + 8 + index * 3
                    if (frequencyOffset + 3 <= offset + length) add(raw.u24le(frequencyOffset))
                }
            }
        }
        return ParsedFormat(raw.u8(offset + 4), subslot, bits, rates, continuous)
    }

    /** UAC2 clock selectors (input pins) and multipliers (single input); anything else is a clock source. */
    private class ClockGraph {
        val selectors = mutableMapOf<Int, List<Int>>()
        val multipliers = mutableMapOf<Int, Int>()

        fun paths(entity: Int): List<UsbClockPath> = resolve(entity, selectorId = 0, selectorPin = 0, depth = 0)
            .distinctBy { it.clockSourceId }

        private fun resolve(entity: Int, selectorId: Int, selectorPin: Int, depth: Int): List<UsbClockPath> {
            if (depth > MAX_CLOCK_DEPTH) return emptyList()
            selectors[entity]?.let { pins ->
                // The outermost selector is the one switched; nested selectors keep their default pin.
                return pins.flatMapIndexed { index, input ->
                    if (selectorId > 0) {
                        resolve(input, selectorId, selectorPin, depth + 1)
                    } else {
                        resolve(input, entity, index + 1, depth + 1)
                    }
                }
            }
            multipliers[entity]?.let { input -> return resolve(input, selectorId, selectorPin, depth + 1) }
            // Unknown entities are treated as clock sources so DACs with sparse descriptors still clock.
            return listOf(UsbClockPath(entity, selectorId, selectorPin))
        }
    }

    private data class DescriptorMetadata(
        val usbAudioClassVersion: Int?,
        val formats: Map<Pair<Int, Int>, ParsedFormat>,
        val audioControlInterfaceNumber: Int?,
        val terminalClockEntities: Map<Int, Int>,
        val terminalLinks: Map<Pair<Int, Int>, Int>,
        val clockGraph: ClockGraph,
    )

    private data class ParsedFormat(
        val channelCount: Int,
        val subslotSizeBytes: Int,
        val bitDepth: Int,
        val sampleRatesHz: Set<Int>,
        val continuousRange: IntRange?,
    )

    private const val MAX_CLOCK_DEPTH = 6

    private fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xff
    private fun ByteArray.u16le(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)
    private fun ByteArray.u24le(offset: Int): Int = u16le(offset) or (u8(offset + 2) shl 16)
}
