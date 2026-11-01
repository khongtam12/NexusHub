package iuh.fit.channelservice.util;

import iuh.fit.channelservice.exception.MediaTooLargeException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class MediaStreams {

    private static final int BUFFER_SIZE = 8192;

    private MediaStreams() {
    }

    public static byte[] readLimited(InputStream input, long maxBytes) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[BUFFER_SIZE];
            long total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new MediaTooLargeException(maxBytes);
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }
}
