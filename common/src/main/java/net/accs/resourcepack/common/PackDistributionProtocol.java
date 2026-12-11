package net.accs.resourcepack.common;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class PackDistributionProtocol {
    public static final int OFFER=1,READY=2,FAILED=3,MAX_BYTES=1024;private static final int VERSION=1;
    public static byte[] offer(UUID id,URI uri){return encode(new Message(OFFER,id,uri.toString()));}public static byte[] ready(UUID id,String v){return encode(new Message(READY,id,v));}public static byte[] failed(UUID id,String v){return encode(new Message(FAILED,id,v));}
    public static Message decode(byte[] bytes){if(bytes==null||bytes.length<19||bytes.length>MAX_BYTES)throw new IllegalArgumentException("invalid distribution message size");try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){if(in.readUnsignedByte()!=VERSION)throw new IllegalArgumentException("unsupported distribution protocol");int kind=in.readUnsignedByte();UUID id=new UUID(in.readLong(),in.readLong());int length=in.readUnsignedShort();if(length<1||length>900||length!=in.available())throw new IllegalArgumentException("invalid distribution value size");String value=new String(in.readNBytes(length),StandardCharsets.UTF_8);if(kind<OFFER||kind>FAILED||value.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("invalid distribution message");return new Message(kind,id,value);}catch(IOException e){throw new IllegalArgumentException("malformed distribution message",e);}}
    private static byte[] encode(Message m){try{byte[] value=m.value().getBytes(StandardCharsets.UTF_8);if(value.length<1||value.length>900)throw new IllegalArgumentException("distribution value is too long");ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(DataOutputStream out=new DataOutputStream(bytes)){out.writeByte(VERSION);out.writeByte(m.kind());out.writeLong(m.requestId().getMostSignificantBits());out.writeLong(m.requestId().getLeastSignificantBits());out.writeShort(value.length);out.write(value);}return bytes.toByteArray();}catch(IOException e){throw new IllegalStateException(e);}}
    public record Message(int kind,UUID requestId,String value){}private PackDistributionProtocol(){}
}
