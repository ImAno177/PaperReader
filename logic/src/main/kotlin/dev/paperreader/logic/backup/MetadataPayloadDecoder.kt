package dev.paperreader.logic.backup

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.AbstractDecoder
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber

@OptIn(ExperimentalSerializationApi::class)
internal fun decodeMetadataPayload(bytes: ByteArray, length: Int = bytes.size): MetadataBackupProto {
    require(length in 0..bytes.size)
    val serializer = MetadataBackupProto.serializer()
    return try {
        serializer.deserialize(OrderedMetadataDecoder(bytes, end = length))
    } catch (_: SerializationException) {
        ProtoBuf.decodeFromByteArray(serializer, if (length == bytes.size) bytes else bytes.copyOf(length))
    }
}

@OptIn(ExperimentalSerializationApi::class)
private class OrderedMetadataDecoder(
    private val bytes: ByteArray,
    private var position: Int = 0,
    private val end: Int = bytes.size,
    private val parent: OrderedMetadataDecoder? = null,
    private var tag: Int = 0,
) : AbstractDecoder() {
    override val serializersModule = EmptySerializersModule()
    private var index = -1

    override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder = when {
        tag == 0 -> this
        descriptor.kind == StructureKind.LIST -> OrderedMetadataDecoder(bytes, position, end, this, tag)
        descriptor.kind == StructureKind.CLASS -> {
            val limit = delimitedEnd()
            OrderedMetadataDecoder(bytes, position, limit, this)
        }
        else -> fallback()
    }

    override fun endStructure(descriptor: SerialDescriptor) {
        if (descriptor.kind != StructureKind.LIST && position != end) fallback()
        parent?.position = position
    }

    override fun decodeElementIndex(descriptor: SerialDescriptor): Int {
        if (descriptor.kind == StructureKind.LIST) {
            if (index >= 0) {
                if (position == end || bytes[position].toInt() != tag) return CompositeDecoder.DECODE_DONE
                position++
            }
            return ++index
        }
        if (position == end) return CompositeDecoder.DECODE_DONE
        tag = bytes[position++].toInt()
        val field = (tag shr 3) - 1
        if (field <= index || field >= descriptor.elementsCount) fallback()
        val number = descriptor.getElementAnnotations(field).singleOrNull() as? ProtoNumber
        if (number?.number != field + 1) fallback()
        index = field
        return field
    }

    private fun varint(): Long {
        var value = 0L
        for (shift in 0..56 step 7) {
            if (position == end) fallback()
            val byte = bytes[position++].toInt()
            value = value or ((byte and 127).toLong() shl shift)
            if (byte >= 0) return value
        }
        fallback()
    }

    private fun delimitedEnd(): Int {
        if (tag and 7 != 2) fallback()
        val length = varint()
        if (length > end - position) fallback()
        return position + length.toInt()
    }

    override fun decodeString(): String {
        val limit = delimitedEnd()
        val value = bytes.decodeToString(position, limit)
        position = limit
        return value
    }

    override fun decodeLong(): Long {
        if (tag and 7 != 0) fallback()
        return varint()
    }

    override fun decodeInt(): Int {
        val value = decodeLong()
        if (value > Int.MAX_VALUE) fallback()
        return value.toInt()
    }

    override fun decodeBoolean(): Boolean = when (decodeLong()) {
        0L -> false
        1L -> true
        else -> fallback()
    }

    override fun decodeDouble(): Double {
        if (tag and 7 != 1 || end - position < 8) fallback()
        var bits = 0L
        for (shift in 0..56 step 8) {
            bits = bits or ((bytes[position++].toLong() and 255L) shl shift)
        }
        return Double.fromBits(bits)
    }

    override fun decodeValue(): Any = fallback()

    private fun fallback(): Nothing = throw SerializationException("Use the general protobuf decoder")
}
