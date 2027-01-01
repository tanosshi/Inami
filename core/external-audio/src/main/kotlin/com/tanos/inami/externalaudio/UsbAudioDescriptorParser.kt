package com.tanos.inami.externalaudio

/**
 * Reads USB Audio Class 1 and 2 playback formats straight from raw descriptor bytes, following what Linux's
 * snd-usb-audio accepts (format.c, pcm.c, implicit.c): only the active configuration is read, and only alternate
 * settings that really carry PCM are offered, so a native-DSD or float alternate setting never receives PCM.
 */
internal object UsbAudioDescriptorParser {
    private const val DESCRIPTOR_DEVICE = 0x01
    private const val DESCRIPTOR_CONFIGURATION = 0x02
    private const val DESCRIPTOR_INTERFACE = 0x04
    private const val DESCRIPTOR_ENDPOINT = 0x05
    private const val DESCRIPTOR_CS_INTERFACE = 0x24
    private const val DESCRIPTOR_CS_ENDPOINT = 0x25
    private const val CLASS_AUDIO = 0x01
    private const val CLASS_VENDOR = VendorUsbDacs.CLASS_VENDOR
    private const val SUBCLASS_CONTROL = 0x01
    private const val SUBCLASS_STREAMING = 0x02
    private const val PROTOCOL_UAC2 = 0x20
    private const val UAC1 = 0x0100
    private const val UAC2 = 0x0200
    private const val VENDOR_ROLAND = 0x0582
    private const val AC_HEADER = 0x01
    private const val AC_INPUT_TERMINAL = 0x02
    private const val AC_CLOCK_SOURCE = 0x0A
    private const val AC_CLOCK_SELECTOR = 0x0B
    private const val AC_CLOCK_MULTIPLIER = 0x0C
    private const val AS_GENERAL = 0x01
    private const val AS_FORMAT_TYPE = 0x02
    private const val EP_GENERAL = 0x01
    private const val FORMAT_TYPE_I = 1
    private const val UAC2_FORMAT_PCM = 1L
    private const val UAC2_FORMAT_IEEE_FLOAT = 1L shl 2
    private const val UAC2_FORMAT_RAW_DATA = 1L shl 31
    private const val UAC1_TAG_PCM = 1
    private const val UAC1_TAG_IEEE_FLOAT = 3
    private const val TRANSFER_ISOCHRONOUS = 1
    private const val SYNC_NONE = 0
    private const val SYNC_ASYNC = 1
    private const val USAGE_FEEDBACK = 1
    private const val USAGE_IMPLICIT_FEEDBACK = 2
    private const val DIRECTION_IN = 0x80
    private const val MAX_CLOCK_DEPTH = 6
    private const val ROLAND_STREAM_PROTOCOL = 2

    /**
     * [activeConfiguration] is the bConfigurationValue in use; raw descriptors from usbfs list every
     * configuration, and only the active one describes the interfaces that can be claimed.
     */
    fun parse(raw: ByteArray, activeConfiguration: Int? = null): Result<UsbAudioCapabilities> = runCatching {
        val layout = Layout.read(raw, activeConfiguration)
        val vendorClass = VendorUsbDacs.describesVendorClass(layout.vendorId, layout.productId)
        val tree = DescriptorTree.read(raw, layout.configurationStart, layout.configurationEnd, vendorClass)
        val quirks = UsbAudioQuirks.flagsFor(layout.vendorId, layout.productId)
        val fixedFormats = VendorUsbDacs.fixedFormats(layout.vendorId, layout.productId)
        val formats = fixedFormats.mapNotNullTo(mutableListOf()) { fixedFormat(tree, it) }
        if (VendorUsbDacs.isEdirolUa(layout.vendorId, layout.productId)) formats += edirolUaFormats(tree)
        val takenInterfaces = formats.map { it.interfaceNumber }.toSet()
        val nonPcm = mutableListOf<UsbNonPcmAlternate>()
        val alternateCounts = tree.alternates.groupingBy { it.interfaceNumber }.eachCount()

        for (alternate in tree.alternates) {
            if (!alternate.isStreaming || alternate.interfaceNumber in takenInterfaces) continue
            val endpoint = alternate.dataEndpoint() ?: continue
            if (endpoint.direction == DIRECTION_IN || endpoint.transferType != TRANSFER_ISOCHRONOUS) continue
            val control = tree.controls[alternate.controlInterface]
            val classVersion = when {
                alternate.protocol == PROTOCOL_UAC2 -> UAC2
                else -> control?.classVersion?.takeIf { it < UAC2 } ?: UAC1
            }
            val uac2 = classVersion >= UAC2
            val format = alternate.typeIFormat(uac2) ?: continue
            val kind = alternate.nonPcmKind(uac2)
                ?: UsbNonPcmKind.VENDOR_DSD.takeIf {
                    UsbAudioQuirks.isVendorDsdAlternate(
                        layout.vendorId,
                        layout.productId,
                        alternate.alternateSetting,
                        layout.bcdDevice,
                    ) || ((quirks and UsbAudioQuirks.ITF_DSD_LAST_ALT) != 0 &&
                        alternate.alternateSetting == (alternateCounts[alternate.interfaceNumber] ?: 0) - 1)
                }
            if (kind != null) {
                nonPcm += UsbNonPcmAlternate(alternate.interfaceNumber, alternate.alternateSetting, kind, format.bitDepth)
                continue
            }
            val implicit = implicitFeedbackFor(tree, alternate, endpoint, quirks, layout)
            val explicit = if (implicit == null) explicitFeedbackFor(alternate, endpoint) else null
            val clockEntity = alternate.terminalLink?.let { control?.terminalClocks?.get(it) }
            formats += UsbAudioFormat(
                interfaceNumber = alternate.interfaceNumber,
                alternateSetting = alternate.alternateSetting,
                endpointAddress = endpoint.address,
                maximumPacketSize = endpoint.maximumPacketSize,
                interval = endpoint.interval,
                channelCount = format.channelCount,
                subslotSizeBytes = format.subslotSizeBytes,
                bitDepth = format.bitDepth,
                sampleRatesHz = format.sampleRatesHz,
                usbAudioClassVersion = classVersion,
                audioControlInterfaceNumber = alternate.controlInterface,
                clockPaths = if (uac2 && clockEntity != null) control?.paths(clockEntity).orEmpty() else emptyList(),
                continuousRateRange = format.continuousRange,
                endpointAttributes = endpoint.attributes,
                feedbackEndpointAddress = explicit?.address,
                feedbackMaximumPacketSize = explicit?.maximumPacketSize ?: 0,
                feedbackInterval = explicit?.interval ?: 0,
                implicitFeedback = implicit,
                alternateRatesHz = UsbAudioQuirks.alternateRates(
                    layout.vendorId,
                    layout.productId,
                    alternate.alternateSetting,
                    alternateCounts[alternate.interfaceNumber] ?: 0,
                    alternate.formatDescriptor?.takeIf { uac2 && it.size == 10 }?.u32le(6)?.toInt(),
                    alternate.validAlternatesReadable,
                ),
                sampleRateControl = uac2 || endpoint.classAttributes?.let { (it and 0x1) != 0 } ?: true,
            )
        }
        if (formats.isEmpty()) {
            throw UsbDescriptorException(
                if (tree.alternates.none(Alternate::isStreaming)) {
                    ExternalAudioError.AudioStreamingInterfaceMissing
                } else {
                    ExternalAudioError.UnsupportedPcmFormat
                },
            )
        }
        val sorted = formats.sortedWith(
            compareBy<UsbAudioFormat> { it.channelCount != 2 }.thenByDescending { it.bitDepth }.thenBy { it.alternateSetting },
        )
        val controls = tree.controls.values
        UsbAudioCapabilities(
            usbAudioClassVersion = sorted.maxOf { it.usbAudioClassVersion ?: 0 },
            formats = sorted,
            audioControlInterfaceCount = tree.controls.size,
            audioStreamingInterfaceCount = (tree.alternates.filter(Alternate::isStreaming).map { it.interfaceNumber } + takenInterfaces)
                .distinct()
                .size,
            supportsDirectPcmExperimental = false,
            vendorId = layout.vendorId,
            productId = layout.productId,
            quirkFlags = quirks,
            configurationValue = layout.configurationValue,
            nonPcmAlternates = nonPcm,
            clockSources = controls.flatMap { it.sources.values }.associateBy(UsbClockSource::id),
            clockSelectors = controls.flatMap { it.selectors.values }.associateBy(UsbClockSelector::id),
        )
    }

    fun activeDescriptorHex(raw: ByteArray, activeConfiguration: Int?): String {
        val layout = runCatching { Layout.read(raw, activeConfiguration) }.getOrNull()
            ?: return raw.joinToString("") { "%02x".format(it) }
        val device = if (layout.deviceEnd > 0) raw.copyOfRange(0, layout.deviceEnd) else ByteArray(0)
        return (device + raw.copyOfRange(layout.configurationStart, layout.configurationEnd))
            .joinToString("") { "%02x".format(it) }
    }

    private fun fixedFormat(tree: DescriptorTree, fixed: VendorUsbDacs.FixedFormat): UsbAudioFormat? {
        val alternate = tree.alternate(fixed.interfaceNumber, fixed.alternateSetting) ?: return null
        val endpoint = alternate.endpoints.firstOrNull {
            it.address == fixed.endpointAddress && it.transferType == TRANSFER_ISOCHRONOUS && it.maximumPacketSize > 0
        } ?: return null
        val implicit = fixed.capture?.let { capture ->
            val source = tree.alternate(capture.interfaceNumber, fixed.alternateSetting)?.endpoints
                ?.firstOrNull { it.address == capture.endpointAddress && it.isIsochronousIn }
                ?.takeIf { capture.always || (endpoint.syncType == SYNC_ASYNC && it.syncType == SYNC_ASYNC) }
                ?: return@let null
            UsbImplicitFeedback(
                interfaceNumber = capture.interfaceNumber,
                alternateSetting = fixed.alternateSetting,
                endpointAddress = source.address,
                maximumPacketSize = source.maximumPacketSize,
                interval = source.interval,
                frameBytes = capture.frameBytes,
            )
        }
        return vendorFormat(
            alternate, endpoint, fixed.channelCount, fixed.subslotBytes, fixed.bitDepth, fixed.ratesHz, fixed.rateControl, implicit,
        ).copy(
            usbAudioClassVersion = if (fixed.clockSourceId != null) UAC2 else UAC1,
            audioControlInterfaceNumber = tree.controls.keys.firstOrNull() ?: fixed.clockSourceId?.let { 0 },
            clockPaths = listOfNotNull(fixed.clockSourceId?.let { UsbClockPath(it) }),
        )
    }

    private fun edirolUaFormats(tree: DescriptorTree): List<UsbAudioFormat> = tree.alternates.mapNotNull { alternate ->
        val endpoint = alternate.endpoints.singleOrNull()
            ?.takeIf { it.direction != DIRECTION_IN && it.transferType == TRANSFER_ISOCHRONOUS }
        val rate = endpoint?.let { VendorUsbDacs.edirolUaRateHz(it.maximumPacketSize) }
        if (alternate.alternateSetting != 1 || rate == null) return@mapNotNull null
        vendorFormat(alternate, endpoint, 2, 3, 24, setOf(rate), rateControl = false, implicit = null)
    }

    private fun vendorFormat(
        alternate: Alternate,
        endpoint: Endpoint,
        channels: Int,
        subslotBytes: Int,
        bits: Int,
        rates: Set<Int>,
        rateControl: Boolean,
        implicit: UsbImplicitFeedback?,
    ): UsbAudioFormat {
        val explicit = if (implicit == null) explicitFeedbackFor(alternate, endpoint) else null
        return UsbAudioFormat(
            interfaceNumber = alternate.interfaceNumber,
            alternateSetting = alternate.alternateSetting,
            endpointAddress = endpoint.address,
            maximumPacketSize = endpoint.maximumPacketSize,
            interval = endpoint.interval,
            channelCount = channels,
            subslotSizeBytes = subslotBytes,
            bitDepth = bits,
            sampleRatesHz = rates,
            usbAudioClassVersion = UAC1,
            endpointAttributes = endpoint.attributes,
            feedbackEndpointAddress = explicit?.address,
            feedbackMaximumPacketSize = explicit?.maximumPacketSize ?: 0,
            feedbackInterval = explicit?.interval ?: 0,
            implicitFeedback = implicit,
            sampleRateControl = rateControl,
        )
    }

    // implicit.c: fixed quirk entries, then generic UAC2 implicit feedback, then the Roland and vendor generic rules.
    private fun implicitFeedbackFor(
        tree: DescriptorTree,
        alternate: Alternate,
        endpoint: Endpoint,
        quirks: Int,
        layout: Layout,
    ): UsbImplicitFeedback? {
        if ((quirks and UsbAudioQuirks.SKIP_IMPLICIT_FEEDBACK) != 0) return null
        UsbAudioQuirks.fixedImplicitFeedback(layout.vendorId, layout.productId)?.let { (address, interfaceNumber) ->
            val source = tree.alternates.filter { it.interfaceNumber == interfaceNumber }.getOrNull(1) ?: return null
            val sourceEndpoint = source.endpoints.firstOrNull { it.address == address } ?: return null
            return source.implicitSource(sourceEndpoint)
        }
        if (endpoint.syncType != SYNC_ASYNC) return null
        if (alternate.protocol == PROTOCOL_UAC2 && alternate.declaredEndpointCount == 1) {
            val source = tree.alternate(alternate.interfaceNumber + 1, alternate.alternateSetting)
            val sourceEndpoint = source?.endpoints?.firstOrNull()
            if (source != null && sourceEndpoint != null &&
                source.interfaceClass == CLASS_AUDIO && source.subclass == SUBCLASS_STREAMING &&
                source.protocol == PROTOCOL_UAC2 &&
                sourceEndpoint.isIsochronousIn && sourceEndpoint.usage == USAGE_IMPLICIT_FEEDBACK
            ) {
                source.implicitSource(sourceEndpoint)?.let { return it }
            }
        }
        if (layout.vendorId == VENDOR_ROLAND && alternate.isRolandStream) {
            val source = tree.alternate(alternate.interfaceNumber + 1, alternate.alternateSetting)?.takeIf { it.isRolandStream }
            val sourceEndpoint = source?.endpoints?.firstOrNull()
            if (sourceEndpoint != null && sourceEndpoint.isIsochronousIn && sourceEndpoint.syncType == SYNC_ASYNC) {
                source.implicitSource(sourceEndpoint)?.let { return it }
            }
        }
        if ((quirks and UsbAudioQuirks.GENERIC_IMPLICIT_FEEDBACK) != 0) {
            for (offset in intArrayOf(1, -1)) {
                val source = tree.alternate(alternate.interfaceNumber + offset, alternate.alternateSetting) ?: continue
                val sourceEndpoint = source.endpoints.firstOrNull() ?: continue
                if ((source.interfaceClass == CLASS_AUDIO || source.interfaceClass == CLASS_VENDOR) &&
                    sourceEndpoint.isIsochronousIn && sourceEndpoint.syncType == SYNC_ASYNC
                ) {
                    source.implicitSource(sourceEndpoint)?.let { return it }
                }
            }
        }
        return null
    }

    // pcm.c snd_usb_audioformat_set_sync_ep: the second endpoint of an asynchronous playback alternate setting.
    private fun explicitFeedbackFor(alternate: Alternate, endpoint: Endpoint): Endpoint? {
        if (endpoint.syncType != SYNC_ASYNC && endpoint.syncType != SYNC_NONE) return null
        val candidate = alternate.endpoints.getOrNull(1) ?: return null
        if (!candidate.isIsochronousIn) return null
        return candidate.takeIf { it.usage == USAGE_FEEDBACK || it.usage == 0 }
    }

    private class Layout(
        val vendorId: Int,
        val productId: Int,
        val bcdDevice: Int,
        val deviceEnd: Int,
        val configurationValue: Int,
        val configurationStart: Int,
        val configurationEnd: Int,
    ) {
        companion object {
            fun read(raw: ByteArray, activeConfiguration: Int?): Layout {
                require(raw.size >= 2) { "No descriptors" }
                var vendorId = 0
                var productId = 0
                var bcdDevice = 0
                var deviceEnd = 0
                val configurations = mutableListOf<Triple<Int, Int, Int>>()
                var offset = 0
                while (offset + 2 <= raw.size) {
                    val length = raw.u8(offset)
                    if (length < 2) break
                    val type = raw.u8(offset + 1)
                    if (type == DESCRIPTOR_DEVICE && length >= 18 && offset + 18 <= raw.size && deviceEnd == 0) {
                        vendorId = raw.u16le(offset + 8)
                        productId = raw.u16le(offset + 10)
                        bcdDevice = raw.u16le(offset + 12)
                        deviceEnd = offset + length
                    }
                    if (type == DESCRIPTOR_CONFIGURATION && length >= 9 && offset + 9 <= raw.size) {
                        val total = raw.u16le(offset + 2).coerceAtLeast(length)
                        configurations += Triple(offset, (offset + total).coerceAtMost(raw.size), raw.u8(offset + 5))
                        offset += total
                        continue
                    }
                    offset += length
                }
                val chosen = configurations.firstOrNull { it.third == activeConfiguration } ?: configurations.firstOrNull()
                return if (chosen == null) {
                    Layout(vendorId, productId, bcdDevice, deviceEnd, activeConfiguration ?: 1, deviceEnd, raw.size)
                } else {
                    Layout(vendorId, productId, bcdDevice, deviceEnd, chosen.third, chosen.first, chosen.second)
                }
            }
        }
    }

    private class Endpoint(
        val address: Int,
        val attributes: Int,
        val maximumPacketSize: Int,
        val interval: Int,
    ) {
        var classAttributes: Int? = null
        val direction: Int get() = address and DIRECTION_IN
        val transferType: Int get() = attributes and 0x3
        val syncType: Int get() = (attributes shr 2) and 0x3
        val usage: Int get() = (attributes shr 4) and 0x3
        val isIsochronousIn: Boolean get() = transferType == TRANSFER_ISOCHRONOUS && direction == DIRECTION_IN
    }

    private class Alternate(
        val interfaceNumber: Int,
        val alternateSetting: Int,
        val declaredEndpointCount: Int,
        val interfaceClass: Int,
        val subclass: Int,
        val protocol: Int,
        val controlInterface: Int?,
        private val vendorClassDescribed: Boolean,
    ) {
        val endpoints = mutableListOf<Endpoint>()
        var terminalLink: Int? = null
        var uac2Formats: Long? = null
        var uac2Channels: Int? = null
        var validAlternatesReadable = false
        var uac1FormatTag: Int? = null
        var formatDescriptor: ByteArray? = null

        /** Vendor-class interfaces also hold MIDI and controls, so only those with a whole audio format count. */
        val isStreaming: Boolean
            get() = (interfaceClass == CLASS_AUDIO && subclass == SUBCLASS_STREAMING) ||
                (vendorClassDescribed && interfaceClass == CLASS_VENDOR && terminalLink != null && formatDescriptor != null)

        val isRolandStream: Boolean
            get() = interfaceClass == CLASS_VENDOR && (subclass == SUBCLASS_STREAMING || protocol == ROLAND_STREAM_PROTOCOL)

        fun dataEndpoint(): Endpoint? = endpoints.firstOrNull()?.takeIf { it.transferType == TRANSFER_ISOCHRONOUS }
            ?: endpoints.firstOrNull { it.transferType == TRANSFER_ISOCHRONOUS && it.direction != DIRECTION_IN }

        // format.c parse_audio_format_i_type: what Linux would register as integer PCM.
        fun nonPcmKind(uac2: Boolean): UsbNonPcmKind? = if (uac2) {
            val bits = uac2Formats ?: 0L
            // A zero bitmap is treated as PCM, as Linux does for firmware that leaves it unset.
            val pcm = (bits and UAC2_FORMAT_PCM) != 0L || bits == 0L
            when {
                pcm -> null
                (bits and UAC2_FORMAT_RAW_DATA) != 0L -> UsbNonPcmKind.RAW_DSD
                (bits and UAC2_FORMAT_IEEE_FLOAT) != 0L -> UsbNonPcmKind.IEEE_FLOAT
                else -> UsbNonPcmKind.OTHER
            }
        } else {
            val tag = uac1FormatTag ?: UAC1_TAG_PCM
            when {
                tag == 0 || tag == UAC1_TAG_PCM || tag >= 64 -> null
                tag == UAC1_TAG_IEEE_FLOAT -> UsbNonPcmKind.IEEE_FLOAT
                else -> UsbNonPcmKind.OTHER
            }
        }

        fun typeIFormat(uac2: Boolean): ParsedFormat? {
            val descriptor = formatDescriptor ?: return null
            if (descriptor.u8(3) != FORMAT_TYPE_I) return null
            return if (uac2) {
                if (descriptor.size < 6) return null
                pcmLayout(descriptor.u8(4), descriptor.u8(5))?.let { (slot, bits) ->
                    ParsedFormat((uac2Channels ?: 2).coerceAtLeast(1), slot, bits, emptySet(), null)
                }
            } else {
                if (descriptor.size < 8) return null
                val (slot, bits) = pcmLayout(descriptor.u8(5), descriptor.u8(6)) ?: return null
                val frequencyType = descriptor.u8(7)
                var continuous: IntRange? = null
                val rates = if (frequencyType == 0) {
                    if (descriptor.size >= 14) {
                        val low = descriptor.u24le(8)
                        val high = descriptor.u24le(11)
                        if (low in 1..high) continuous = low..high
                    }
                    emptySet()
                } else {
                    (0 until frequencyType).mapNotNull { index ->
                        val at = 8 + index * 3
                        if (at + 3 <= descriptor.size) descriptor.u24le(at).takeIf { it > 0 } else null
                    }.toSet()
                }
                ParsedFormat(descriptor.u8(4).coerceAtLeast(1), slot, bits, rates, continuous)
            }
        }

        fun implicitSource(endpoint: Endpoint): UsbImplicitFeedback? {
            val uac2 = protocol == PROTOCOL_UAC2
            val format = typeIFormat(uac2) ?: return null
            return UsbImplicitFeedback(
                interfaceNumber = interfaceNumber,
                alternateSetting = alternateSetting,
                endpointAddress = endpoint.address,
                maximumPacketSize = endpoint.maximumPacketSize,
                interval = endpoint.interval,
                frameBytes = format.channelCount * format.subslotSizeBytes,
            )
        }

        private fun pcmLayout(subslot: Int, declaredBits: Int): Pair<Int, Int>? {
            if (subslot !in 2..4) return null
            val bits = if (declaredBits == 0) subslot * 8 else declaredBits.coerceAtMost(subslot * 8)
            return if (bits >= 16) subslot to bits else null
        }
    }

    private class AudioControl(val interfaceNumber: Int) {
        var classVersion: Int? = null
        val terminalClocks = mutableMapOf<Int, Int>()
        val sources = mutableMapOf<Int, UsbClockSource>()
        val selectors = mutableMapOf<Int, UsbClockSelector>()
        val selectorInputs = mutableMapOf<Int, List<Int>>()
        val multipliers = mutableMapOf<Int, Int>()

        fun paths(entity: Int): List<UsbClockPath> =
            resolve(entity, selectorId = 0, selectorPin = 0, depth = 0).distinctBy { it.clockSourceId }

        private fun resolve(entity: Int, selectorId: Int, selectorPin: Int, depth: Int): List<UsbClockPath> {
            if (depth > MAX_CLOCK_DEPTH) return emptyList()
            selectorInputs[entity]?.let { inputs ->
                // The outermost selector is the one switched; nested selectors keep their current pin.
                return inputs.flatMapIndexed { index, input ->
                    if (selectorId > 0) {
                        resolve(input, selectorId, selectorPin, depth + 1)
                    } else {
                        resolve(input, entity, index + 1, depth + 1)
                    }
                }
            }
            multipliers[entity]?.let { input -> return resolve(input, selectorId, selectorPin, depth + 1) }
            // Undeclared entities still clock: DACs with sparse descriptors keep working.
            return listOf(UsbClockPath(entity, selectorId, selectorPin))
        }
    }

    private class DescriptorTree(
        val alternates: List<Alternate>,
        val controls: Map<Int, AudioControl>,
    ) {
        fun alternate(interfaceNumber: Int, alternateSetting: Int): Alternate? =
            alternates.firstOrNull { it.interfaceNumber == interfaceNumber && it.alternateSetting == alternateSetting }

        companion object {
            fun read(raw: ByteArray, start: Int, end: Int, vendorClassDescribed: Boolean): DescriptorTree {
                val alternates = mutableListOf<Alternate>()
                val controls = linkedMapOf<Int, AudioControl>()
                var current: Alternate? = null
                var currentControl: AudioControl? = null
                var offset = start
                while (offset + 2 <= end) {
                    val length = raw.u8(offset)
                    if (length < 2 || offset + length > end) break
                    val descriptor = raw.copyOfRange(offset, offset + length)
                    when (descriptor.u8(1)) {
                        DESCRIPTOR_INTERFACE -> if (length >= 9) {
                            val number = descriptor.u8(2)
                            val interfaceClass = descriptor.u8(5)
                            val subclass = descriptor.u8(6)
                            val audio = interfaceClass == CLASS_AUDIO || (vendorClassDescribed && interfaceClass == CLASS_VENDOR)
                            if (audio && subclass == SUBCLASS_CONTROL) {
                                currentControl = controls.getOrPut(number) { AudioControl(number) }
                            }
                            current = Alternate(
                                interfaceNumber = number,
                                alternateSetting = descriptor.u8(3),
                                declaredEndpointCount = descriptor.u8(4),
                                interfaceClass = interfaceClass,
                                subclass = subclass,
                                protocol = descriptor.u8(7),
                                controlInterface = currentControl?.interfaceNumber,
                                vendorClassDescribed = vendorClassDescribed,
                            ).also(alternates::add)
                        }
                        DESCRIPTOR_ENDPOINT -> if (length >= 7) {
                            current?.endpoints?.add(
                                Endpoint(descriptor.u8(2), descriptor.u8(3), descriptor.u16le(4), descriptor.u8(6)),
                            )
                        }
                        DESCRIPTOR_CS_ENDPOINT -> if (length >= 4 && descriptor.u8(2) == EP_GENERAL) {
                            current?.endpoints?.lastOrNull()?.classAttributes = descriptor.u8(3)
                        }
                        DESCRIPTOR_CS_INTERFACE -> if (length >= 3) {
                            val alternate = current
                            val vendor = vendorClassDescribed && alternate?.interfaceClass == CLASS_VENDOR
                            if (alternate != null && (vendor || alternate.interfaceClass == CLASS_AUDIO)) {
                                when {
                                    alternate.subclass == SUBCLASS_CONTROL ->
                                        controls[alternate.interfaceNumber]?.let { readControl(it, descriptor) }
                                    vendor || alternate.subclass == SUBCLASS_STREAMING -> readStreaming(alternate, descriptor)
                                }
                            }
                        }
                    }
                    offset += length
                }
                return DescriptorTree(alternates, controls)
            }

            private fun readControl(control: AudioControl, descriptor: ByteArray) {
                val length = descriptor.size
                val uac2 = (control.classVersion ?: 0) >= UAC2
                when (descriptor.u8(2)) {
                    AC_HEADER -> if (length >= 5 && control.classVersion == null) control.classVersion = descriptor.u16le(3)
                    AC_INPUT_TERMINAL -> if (uac2 && length >= 8) control.terminalClocks[descriptor.u8(3)] = descriptor.u8(7)
                    AC_CLOCK_SOURCE -> if (uac2 && length >= 6) {
                        val id = descriptor.u8(3)
                        control.sources[id] = UsbClockSource(id, descriptor.u8(4), descriptor.u8(5))
                    }
                    AC_CLOCK_SELECTOR -> if (uac2 && length >= 5) {
                        val id = descriptor.u8(3)
                        val pins = descriptor.u8(4)
                        val inputs = (0 until pins).filter { 5 + it < length }.map { descriptor.u8(5 + it) }
                        control.selectorInputs[id] = inputs
                        val controls = if (5 + pins < length) descriptor.u8(5 + pins) else 0x3
                        control.selectors[id] = UsbClockSelector(id, inputs.size, controls)
                    }
                    AC_CLOCK_MULTIPLIER -> if (uac2 && length >= 5) control.multipliers[descriptor.u8(3)] = descriptor.u8(4)
                }
            }

            private fun readStreaming(alternate: Alternate, descriptor: ByteArray) {
                val length = descriptor.size
                when (descriptor.u8(2)) {
                    AS_GENERAL -> if (length >= 4) {
                        alternate.terminalLink = descriptor.u8(3)
                        if (alternate.protocol == PROTOCOL_UAC2) {
                            if (length >= 6) alternate.validAlternatesReadable = (descriptor.u8(5) and 0x4) != 0
                            if (length >= 10) alternate.uac2Formats = descriptor.u32le(6)
                            if (length >= 11) alternate.uac2Channels = descriptor.u8(10)
                        } else if (length >= 7) {
                            alternate.uac1FormatTag = descriptor.u16le(5)
                        }
                    }
                    AS_FORMAT_TYPE -> if (length >= 4 && alternate.formatDescriptor == null) {
                        alternate.formatDescriptor = descriptor
                    }
                }
            }
        }
    }

    private class ParsedFormat(
        val channelCount: Int,
        val subslotSizeBytes: Int,
        val bitDepth: Int,
        val sampleRatesHz: Set<Int>,
        val continuousRange: IntRange?,
    )

    private fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xff
    private fun ByteArray.u16le(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)
    private fun ByteArray.u24le(offset: Int): Int = u16le(offset) or (u8(offset + 2) shl 16)
    private fun ByteArray.u32le(offset: Int): Long = u24le(offset).toLong() or (u8(offset + 3).toLong() shl 24)
}

internal class UsbDescriptorException(val error: ExternalAudioError) : Exception(error.toString())
