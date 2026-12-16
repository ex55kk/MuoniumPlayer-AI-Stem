package com.muoniumplayer.core.ncm.music;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.stream.Stream;

/** One writer. A verified marker is the commit point, never the length of the live PCM file. */
final class StemCache {
    static final String MODEL = "099b5be76c1f6922124d07f850250f39d1f33f254a0b8cc90f4ec0dfd0912329";
    record Input(Path path,long offset,int frames,int channels,int rate,String type) {
        int output() { return Math.toIntExact((frames*44100L+rate-1)/rate); }
        String key(String source) throws IOException {
            long size = (long)frames*channels*Integer.parseInt(type.substring(1));
            return digest(path,offset,size,"stems-v1/4x2/f32le/44100/"+MODEL+"/"+type+"/"+channels+"/"+rate+"/"+source);
        }
    }
    static String digest(Path file,long offset,long size,String salt) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(),"r")) {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            hash.update(salt.getBytes(StandardCharsets.UTF_8));
            in.seek(offset);
            byte[] buf = new byte[131072];
            while (size>0) {
                int n = in.read(buf,0,(int)Math.min(size,buf.length));
                if (n<0) throw new EOFException();
                hash.update(buf,0,n);
                size-=n;
            }
            return HexFormat.of().formatHex(hash.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    final Path dir, file, marker;
    final long size;
    StemCache(Path dir,String key,int frames) throws IOException {
        this.dir = Files.createDirectories(dir);
        file = dir.resolve(key+".pcm");
        marker = dir.resolve(key+".done");
        size = frames*32L;
    }
    boolean valid() throws IOException {
        if (Files.isRegularFile(marker) && Files.size(marker)==64 && Files.isRegularFile(file)
                && Files.size(file)==size && Files.readString(marker).equals(digest(file,0,size,""))) {
            Files.setLastModifiedTime(file,java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
            return true;
        }
        clear();
        return false;
    }
    void commit() throws IOException {
        if (Files.size(file)!=size) throw new IOException("Partial stem output");
        Path tmp = marker.resolveSibling(marker.getFileName()+".tmp");
        Files.writeString(tmp,digest(file,0,size,""));
        Files.move(tmp,marker,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    void clear() throws IOException {
        Files.deleteIfExists(marker);
        Files.deleteIfExists(file);
    }
    static long prune(Path dir,long limit,Set<Path> protectedFiles) throws IOException {
        long used = 0;
        List<File> entries;
        try (Stream<Path> files = Files.list(dir)) {
            entries = files.map(Path::toFile).filter(f -> f.getName().matches("[0-9a-f]{64}\\.pcm"))
                    .sorted(Comparator.comparingLong(File::lastModified)).toList();
        }
        for (File f : entries) used += f.length();
        for (File f : entries) {
            if (protectedFiles.contains(f.toPath())) continue;
            Path done = f.toPath().resolveSibling(f.getName().replace(".pcm",".done"));
            if (used <= limit && Files.exists(done)) continue;
            long bytes = f.length();
            Files.deleteIfExists(done);
            Files.deleteIfExists(f.toPath());
            used -= bytes;
        }
        return used;
    }
}
