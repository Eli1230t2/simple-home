package io.github.eli1230t2.simplehome;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

final class Net {
    private Net() {}

    static String text(String url) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy(url, out);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    static void copy(String url, OutputStream out) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setRequestProperty("User-Agent", "SimpleHome");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                in.transferTo(out);
            }
        } finally {
            c.disconnect();
        }
    }
}
