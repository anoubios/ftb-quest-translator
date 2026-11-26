package com.fqt.fqtmod.translation;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * An HTTP/1.1 response read from a raw socket (Google's DoH route). Chunk and Content-Length
 * sizes count bytes, so the body is collected as bytes and decoded as UTF-8 only once at the end:
 * counting decoded characters instead misreads any response with non-Latin text that arrives in
 * several chunks.
 */
record RawHttpResponse(int status, String body) {
    /** Larger than any translation response; a broken size cannot make the game allocate gigabytes. */
    private static final long MAX_BODY_BYTES = 16L * 1024 * 1024;

    static RawHttpResponse read(InputStream stream) throws IOException {
        InputStream in = new BufferedInputStream(stream);
        String statusLine = readLine(in);
        if (statusLine == null) throw new EOFException("No response");
        String[] parts = statusLine.split(" ");
        if (parts.length < 2) throw new IOException("Not an HTTP status line: " + statusLine);
        int status;
        try {
            status = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new IOException("Not an HTTP status line: " + statusLine, e);
        }

        boolean chunked = false;
        long contentLength = -1;
        String header;
        while ((header = readLine(in)) != null && !header.isEmpty()) {
            int colon = header.indexOf(':');
            if (colon < 0) continue;
            String name = header.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = header.substring(colon + 1).trim();
            if (name.equals("transfer-encoding")) {
                chunked = value.toLowerCase(Locale.ROOT).contains("chunked");
            } else if (name.equals("content-length")) {
                try {
                    contentLength = Long.parseLong(value);
                } catch (NumberFormatException e) {
                    throw new IOException("Invalid Content-Length: " + value, e);
                }
            }
        }

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (chunked) {
            while (true) {
                String sizeLine = readLine(in);
                if (sizeLine == null) throw new EOFException("Response ended inside a chunked body");
                int extension = sizeLine.indexOf(';');
                String size = (extension < 0 ? sizeLine : sizeLine.substring(0, extension)).trim();
                if (size.isEmpty()) continue;
                long chunkSize;
                try {
                    chunkSize = Long.parseLong(size, 16);
                } catch (NumberFormatException e) {
                    throw new IOException("Invalid chunk size: " + sizeLine, e);
                }
                if (chunkSize == 0) break; // Trailers are not needed: the request asked to close the connection.
                copy(in, body, chunkSize);
                readLine(in); // CRLF after the chunk data
            }
        } else if (contentLength >= 0) {
            copy(in, body, contentLength);
        } else {
            byte[] buffer = new byte[8192];
            for (int read; (read = in.read(buffer)) != -1; ) {
                checkSize(body.size() + (long) read);
                body.write(buffer, 0, read);
            }
        }
        return new RawHttpResponse(status, body.toString(StandardCharsets.UTF_8));
    }

    private static void copy(InputStream in, ByteArrayOutputStream body, long count) throws IOException {
        checkSize(body.size() + count);
        byte[] buffer = new byte[8192];
        long remaining = count;
        while (remaining > 0) {
            int read = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (read == -1) throw new EOFException("Response ended " + remaining + " bytes early");
            body.write(buffer, 0, read);
            remaining -= read;
        }
    }

    private static void checkSize(long size) throws IOException {
        if (size > MAX_BODY_BYTES) throw new IOException("Response is larger than " + MAX_BODY_BYTES + " bytes");
    }

    /** Status, header and chunk-size lines are ASCII; returns null at the end of the stream. */
    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int next;
        while ((next = in.read()) != -1 && next != '\n') {
            if (line.size() >= 16 * 1024) throw new IOException("HTTP line too long");
            line.write(next);
        }
        if (next == -1 && line.size() == 0) return null;
        String text = line.toString(StandardCharsets.ISO_8859_1);
        return text.endsWith("\r") ? text.substring(0, text.length() - 1) : text;
    }
}
