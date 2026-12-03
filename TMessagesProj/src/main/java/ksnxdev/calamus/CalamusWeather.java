package ksnxdev.calamus;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import javax.net.ssl.HttpsURLConnection;

public final class CalamusWeather {
    private static final String ENDPOINT = "https://api.met.no/weatherapi/locationforecast/2.0/compact";
    private static final long DEFAULT_REFRESH = 30 * 60_000L;
    private static final long MIN_REFRESH = 15 * 60_000L;
    private static final int MAX_RESPONSE = 256 * 1024;
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final DispatchQueue queue = new DispatchQueue("calamusWeather");
    private static final ArrayList<Runnable> listeners = new ArrayList<>();
    private static final Runnable refreshTask = CalamusWeather::refresh;
    private static Location location;
    private static Location loading;
    private static Forecast forecast;
    private static boolean initialized;
    private static long nextCheck;

    private CalamusWeather() {}

    public static Location getLocation() {
        if (!initialized) {
            initialized = true;
            SharedPreferences prefs = preferences();
            String city = prefs.getString("city", null);
            if (city != null) {
                location = new Location(city, prefs.getString("country", ""),
                        prefs.getString("lat", ""), prefs.getString("lon", ""));
            }
        }
        return location;
    }

    public static String getTitle() {
        if (getLocation() == null || forecast == null) return null;
        return LocaleController.formatString(R.string.CalamusWeatherTitle, location.city, forecast.degrees);
    }

    public static void addListener(Runnable listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
        refresh();
    }

    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
        if (listeners.isEmpty()) AndroidUtilities.cancelRunOnUIThread(refreshTask);
    }

    public static void findLocation(String city, String country, Consumer<Location> result) {
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        queue.postRunnable(() -> {
            Location match;
            try {
                match = lookup(city, country, locale);
            } catch (IOException e) {
                match = null;
            }
            Location found = match;
            AndroidUtilities.runOnUIThread(() -> result.accept(found));
        });
    }

    public static void setLocation(Location value) {
        initialized = true;
        location = value;
        forecast = null;
        nextCheck = 0;
        SharedPreferences.Editor editor = preferences().edit();
        if (value == null) {
            editor.remove("city").remove("country").remove("lat").remove("lon");
        } else {
            editor.putString("city", value.city).putString("country", value.country)
                    .putString("lat", value.latitude).putString("lon", value.longitude);
        }
        editor.apply();
        notifyChanged();
        refresh();
    }

    private static void refresh() {
        AndroidUtilities.cancelRunOnUIThread(refreshTask);
        Location selected = getLocation();
        if (selected == null || listeners.isEmpty()) return;
        long remaining = nextCheck - System.currentTimeMillis();
        if (remaining > 0) {
            AndroidUtilities.runOnUIThread(refreshTask, remaining);
            return;
        }
        if (loading == selected) return;
        loading = selected;
        queue.postRunnable(() -> {
            Forecast result = null;
            long next = System.currentTimeMillis() + DEFAULT_REFRESH;
            try {
                Forecast cached = readCached(selected);
                if (cached != null && cached.expiresAt > System.currentTimeMillis()) {
                    result = cached;
                } else {
                    result = fetch(selected, cached);
                }
                next = result.expiresAt;
            } catch (Exception ignored) {
            }
            Forecast fetched = result;
            long nextRefresh = next;
            AndroidUtilities.runOnUIThread(() -> complete(selected, fetched, nextRefresh));
        });
    }

    private static void complete(Location selected, Forecast fetched, long next) {
        if (loading == selected) loading = null;
        if (location != selected) return;
        forecast = fetched;
        nextCheck = next;
        if (fetched != null) {
            preferences().edit().putString("forecastLocation", selected.coordinates())
                    .putInt("degrees", fetched.degrees).putLong("expires", fetched.expiresAt)
                    .putLong("modified", fetched.lastModified).apply();
        }
        notifyChanged();
        refresh();
    }

    private static void notifyChanged() {
        for (Runnable listener : new ArrayList<>(listeners)) listener.run();
    }

    private static Forecast readCached(Location selected) {
        SharedPreferences prefs = preferences();
        if (!selected.coordinates().equals(prefs.getString("forecastLocation", ""))) return null;
        return new Forecast(prefs.getInt("degrees", 0), prefs.getLong("expires", 0), prefs.getLong("modified", 0));
    }

    private static Forecast fetch(Location selected, Forecast cached) throws Exception {
        URL url = new URL(ENDPOINT + "?lat=" + selected.latitude + "&lon=" + selected.longitude);
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(6000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "Calamus/" + BuildConfig.CALAMUS_VERSION_NAME.replace(' ', '-')
                + " https://github.com/ksnxdev/Calamus");
        if (cached != null && cached.lastModified > 0) connection.setIfModifiedSince(cached.lastModified);
        try {
            int status = connection.getResponseCode();
            long expires = connection.getExpiration();
            long now = System.currentTimeMillis();
            expires = expires > 0 ? Math.max(now + MIN_REFRESH, expires) : now + DEFAULT_REFRESH;
            expires += ThreadLocalRandom.current().nextLong(3 * 60_000L);
            if (status == HttpsURLConnection.HTTP_NOT_MODIFIED && cached != null) {
                return new Forecast(cached.degrees, expires, cached.lastModified);
            }
            if (status != HttpsURLConnection.HTTP_OK && status != HttpsURLConnection.HTTP_NOT_AUTHORITATIVE) {
                throw new IOException("Weather service returned HTTP " + status);
            }
            StringBuilder body = new StringBuilder();
            try (InputStreamReader input = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
                char[] buffer = new char[4096];
                int length;
                while ((length = input.read(buffer)) != -1) {
                    if (body.length() + length > MAX_RESPONSE) throw new IOException("Weather response is too large");
                    body.append(buffer, 0, length);
                }
            }
            JSONObject current = new JSONObject(body.toString()).getJSONObject("properties")
                    .getJSONArray("timeseries").getJSONObject(0);
            double temperature = current.getJSONObject("data").getJSONObject("instant")
                    .getJSONObject("details").getDouble("air_temperature");
            if (!Double.isFinite(temperature) || Math.abs(temperature) > 100) throw new IOException("Invalid weather temperature");
            return new Forecast((int) Math.round(temperature), expires, connection.getLastModified());
        } finally {
            connection.disconnect();
        }
    }

    private static Location lookup(String city, String country, Locale locale) throws IOException {
        String query = normalize(city);
        String code = countryCode(country, locale);
        if (query.isEmpty() || code == null) return null;
        try (BufferedReader rows = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                ApplicationLoader.applicationContext.getAssets().open("calamus_weather_cities.tsv.gzip")), StandardCharsets.UTF_8))) {
            String row;
            while ((row = rows.readLine()) != null) {
                int comparison = code.compareTo(row.substring(0, 2));
                if (comparison < 0) break;
                if (comparison != 0) continue;
                String[] columns = row.split("\t", 4);
                for (String name : columns[3].split("\\|")) {
                    if (query.equals(name)) {
                        String display = city.trim();
                        int first = display.offsetByCodePoints(0, 1);
                        display = display.substring(0, first).toUpperCase(locale) + display.substring(first);
                        return new Location(display, code, columns[1], columns[2]);
                    }
                }
            }
        }
        return null;
    }

    private static String countryCode(String country, Locale locale) {
        String query = normalize(country);
        for (String iso : Locale.getISOCountries()) {
            Locale place = new Locale("", iso);
            if (iso.equalsIgnoreCase(query) || normalize(place.getDisplayCountry(locale)).equals(query)
                    || normalize(place.getDisplayCountry(Locale.ENGLISH)).equals(query)
                    || normalize(place.getDisplayCountry(new Locale("ru"))).equals(query)) return iso;
        }
        return null;
    }

    private static String normalize(String text) {
        String normalized = Normalizer.normalize(text.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFKD);
        return SPACES.matcher(MARKS.matcher(normalized).replaceAll("")).replaceAll(" ");
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("calamus_weather", Context.MODE_PRIVATE);
    }

    public static final class Location {
        public final String city;
        public final String country;
        private final String latitude;
        private final String longitude;

        private Location(String city, String country, String latitude, String longitude) {
            this.city = city;
            this.country = country;
            this.latitude = latitude;
            this.longitude = longitude;
        }

        public String countryName() {
            return new Locale("", country).getDisplayCountry(LocaleController.getInstance().getCurrentLocale());
        }

        private String coordinates() {
            return latitude + "," + longitude;
        }
    }

    private static final class Forecast {
        final int degrees;
        final long expiresAt;
        final long lastModified;

        Forecast(int degrees, long expiresAt, long lastModified) {
            this.degrees = degrees;
            this.expiresAt = expiresAt;
            this.lastModified = lastModified;
        }
    }
}
