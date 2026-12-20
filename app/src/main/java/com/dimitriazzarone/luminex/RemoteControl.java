package com.dimitriazzarone.luminex;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Collegamento con il server Luminex AI (Cloudflare Worker).
 * Interroga /device/next per ricevere i comandi e invia a /device/result
 * il risultato delle letture. Il token resta soltanto sul dispositivo.
 */
public class RemoteControl {

    public interface Listener {
        void onCommand(JSONObject command);

        void onStatus(String status);
    }

    private static final String PREFS = "luminex_remote";
    private static final String KEY_URL = "server_url";
    private static final String KEY_TOKEN = "device_token";
    private static final long POLL_MS = 1500;
    private static final long ERROR_MS = 6000;

    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("luminex-remote");
    private final Handler background;
    private final Listener listener;

    private volatile boolean running = false;
    private String lastStatus = "";

    public RemoteControl(Context context, Listener listener) {
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.listener = listener;
        thread.start();
        background = new Handler(thread.getLooper());
    }

    public String getBaseUrl() {
        return prefs.getString(KEY_URL, "");
    }

    public boolean isConfigured() {
        return !getBaseUrl().isEmpty() && !prefs.getString(KEY_TOKEN, "").isEmpty();
    }

    /** Salva indirizzo e token; un token vuoto lascia quello gia' salvato. */
    public boolean save(String url, String token) {
        String cleanUrl = url == null ? "" : url.trim();
        while (cleanUrl.endsWith("/")) {
            cleanUrl = cleanUrl.substring(0, cleanUrl.length() - 1);
        }
        if (!cleanUrl.startsWith("https://") || cleanUrl.length() < 12) {
            return false;
        }

        SharedPreferences.Editor editor = prefs.edit().putString(KEY_URL, cleanUrl);
        if (token != null && !token.trim().isEmpty()) {
            editor.putString(KEY_TOKEN, token.trim());
        }
        editor.apply();
        return true;
    }

    public void start() {
        if (running || !isConfigured()) {
            return;
        }
        running = true;
        lastStatus = "";
        background.post(this::poll);
    }

    public void stop() {
        running = false;
        background.removeCallbacksAndMessages(null);
    }

    public void destroy() {
        stop();
        thread.quitSafely();
    }

    public void sendResult(final JSONObject result) {
        background.post(() -> {
            try {
                HttpURLConnection connection = open("/device/result", "POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                byte[] body = result.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body);
                }
                int code = connection.getResponseCode();
                drain(connection);
                if (code != 200) {
                    status("Invio risultato non riuscito (" + code + ")");
                }
            } catch (Exception exception) {
                status("Invio risultato non riuscito: " + exception.getMessage());
            }
        });
    }

    private void poll() {
        if (!running) {
            return;
        }

        long next = POLL_MS;
        try {
            HttpURLConnection connection = open("/device/next", "GET");
            int code = connection.getResponseCode();

            if (code == 200) {
                String body = read(connection.getInputStream());
                final JSONObject command = new JSONObject(body);
                status("Collegato");
                main.post(() -> listener.onCommand(command));
            } else if (code == 204) {
                status("Collegato");
            } else if (code == 401) {
                status("Token non valido");
                next = ERROR_MS;
            } else {
                status("Errore del server (" + code + ")");
                next = ERROR_MS;
            }
            connection.disconnect();
        } catch (Exception exception) {
            status("Server non raggiungibile");
            next = ERROR_MS;
        }

        if (running) {
            background.postDelayed(this::poll, next);
        }
    }

    private HttpURLConnection open(String path, String method) throws IOException {
        URL url = new URL(getBaseUrl() + path);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setUseCaches(false);
        connection.setRequestProperty(
                "Authorization",
                "Bearer " + prefs.getString(KEY_TOKEN, "")
        );
        return connection;
    }

    private static String read(InputStream stream) throws IOException {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    private static void drain(HttpURLConnection connection) {
        try {
            InputStream stream = connection.getResponseCode() >= 400
                    ? connection.getErrorStream()
                    : connection.getInputStream();
            if (stream != null) {
                read(stream);
            }
        } catch (IOException ignored) {
            // niente da fare: la connessione viene comunque chiusa
        } finally {
            connection.disconnect();
        }
    }

    private void status(final String value) {
        if (value.equals(lastStatus)) {
            return;
        }
        lastStatus = value;
        main.post(() -> listener.onStatus(value));
    }
}
