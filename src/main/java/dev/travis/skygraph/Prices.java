package dev.travis.skygraph;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

/** Downloads and caches price history off the render thread. */
public final class Prices {
	private static final String COFL = "https://sky.coflnet.com/api";
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

	public enum Range {
		D1("1D", 1, "day"), W1("1W", 7, "week"), M1("1M", 30, "month"), M3("3M", 90, "full");

		public final String label, path;
		public final int days;

		Range(String label, int days, String path) {
			this.label = label;
			this.days = days;
			this.path = path;
		}
	}

	/** main = lowest sale (auction) or instant buy (bazaar); other = average sale or instant sell. */
	public record Series(long[] time, double[] main, double[] other, double current, double currentSell) {}

	private record Key(ItemKey item, Range range) {}

	private record Entry(CompletableFuture<Series> future, long created) {}

	private static final Map<Key, Entry> CACHE = new HashMap<>();
	private static final ArrayDeque<Long> RECENT = new ArrayDeque<>();
	private static volatile Set<String> bazaarIds;
	private static long bazaarAttempt;

	/** Null until the product list has arrived. */
	public static Set<String> bazaarIds() {
		long now = System.currentTimeMillis();
		if (bazaarIds == null && now - bazaarAttempt > 30_000) {
			bazaarAttempt = now;
			get("https://api.hypixel.net/v2/skyblock/bazaar").thenAccept(json ->
					bazaarIds = new HashSet<>(json.getAsJsonObject().getAsJsonObject("products").keySet()));
		}
		return bazaarIds;
	}

	/** Returns the cached or in-flight request, or null if we are holding back to respect rate limits. */
	public static CompletableFuture<Series> series(ItemKey key, Range range) {
		long now = System.currentTimeMillis();
		Entry e = CACHE.get(new Key(key, range));
		if (e != null) {
			long ttl = e.future.isCompletedExceptionally() ? 30_000 : 600_000;
			if (!e.future.isDone() || now - e.created < ttl) return e.future;
		}
		// SkyCofl allows 30 requests / 10 s and 100 / min; one item costs up to 3.
		while (!RECENT.isEmpty() && now - RECENT.peek() > 60_000) RECENT.poll();
		long burst = RECENT.stream().filter(t -> now - t < 10_000).count();
		if (burst >= 8 || RECENT.size() >= 30) return null;
		RECENT.add(now);
		CompletableFuture<Series> f = key.bazaar() ? bazaar(key.tag(), range) : auction(key, range);
		CACHE.put(new Key(key, range), new Entry(f, now));
		return f;
	}

	private static CompletableFuture<Series> bazaar(String tag, Range range) {
		Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		String base = COFL + "/bazaar/" + enc(tag);
		var history = get(base + (range.days <= 7 ? "/history/" + range.path
				: "/history?start=" + end.minus(range.days, ChronoUnit.DAYS) + "&end=" + end));
		var snapshot = get(base + "/snapshot")
				.thenApply(j -> new double[] {j.getAsJsonObject().get("buyPrice").getAsDouble(),
						j.getAsJsonObject().get("sellPrice").getAsDouble()})
				.exceptionally(t -> new double[] {Double.NaN, Double.NaN});
		return history.thenCombine(snapshot, (json, now) -> {
			TreeMap<Long, double[]> points = new TreeMap<>();
			read(json, "timestamp", "buy", "sell", points);
			if (now[0] > 0) points.put(end.toEpochMilli(), now.clone());
			return build(points, now[0], now[1]);
		});
	}

	private static CompletableFuture<Series> auction(ItemKey key, Range range) {
		String base = COFL + "/item/price/" + enc(key.tag()) + "/history/";
		// Only day/week/month accept filters, so pets (rarity filter) never reach 3M.
		String filter = key.rarity() != null ? "?Rarity=" + enc(key.rarity()) : "";
		boolean long3 = range == Range.M3;
		var recentData = get(base + (long3 ? "month" : range.path) + filter);
		var older = long3 ? get(base + "full") : CompletableFuture.<JsonElement>completedFuture(null);
		var lbin = get(COFL + "/auctions/tag/" + enc(key.tag()) + "/active/bin")
				.thenApply(j -> lowest(j, key.rarity()))
				.exceptionally(t -> Double.NaN);
		return recentData.thenCombine(older, (r, full) -> {
			TreeMap<Long, double[]> recent = new TreeMap<>();
			read(r, "time", "min", "avg", recent);
			TreeMap<Long, double[]> points = new TreeMap<>();
			if (full != null) read(full, "time", "min", "avg", points);
			points.headMap(Instant.now().minus(range.days, ChronoUnit.DAYS).toEpochMilli()).clear();
			if (!recent.isEmpty()) points.tailMap(recent.firstKey()).clear();
			points.putAll(recent);
			return points;
		}).thenCombine(lbin, (points, current) -> build(points, current, Double.NaN));
	}

	private static double lowest(JsonElement json, String rarity) {
		double best = Double.NaN;
		for (JsonElement el : json.getAsJsonArray()) {
			JsonObject a = el.getAsJsonObject();
			if (rarity != null && (!a.has("tier") || !a.get("tier").getAsString().equalsIgnoreCase(rarity))) continue;
			double price = a.get("startingBid").getAsDouble() / Math.max(1, a.has("count") ? a.get("count").getAsInt() : 1);
			if (!(price >= best)) best = price;
		}
		return best;
	}

	private static void read(JsonElement json, String timeKey, String mainKey, String avgKey, Map<Long, double[]> into) {
		for (JsonElement el : json.getAsJsonArray()) {
			JsonObject o = el.getAsJsonObject();
			if (!o.has(timeKey) || !o.has(mainKey) || o.get(mainKey).isJsonNull()) continue;
			double avg = o.has(avgKey) && !o.get(avgKey).isJsonNull() ? o.get(avgKey).getAsDouble() : 0;
			into.put(millis(o.get(timeKey).getAsString()), new double[] {o.get(mainKey).getAsDouble(), avg});
		}
	}

	private static long millis(String s) {
		boolean zoned = s.endsWith("Z") || s.indexOf('+') > 0;
		return (zoned ? OffsetDateTime.parse(s).toInstant() : LocalDateTime.parse(s).toInstant(ZoneOffset.UTC)).toEpochMilli();
	}

	private static Series build(TreeMap<Long, double[]> points, double current, double currentSell) {
		long[] time = points.keySet().stream().mapToLong(Long::longValue).toArray();
		double[] main = points.values().stream().mapToDouble(v -> v[0]).toArray();
		double[] other = points.values().stream().mapToDouble(v -> v[1]).toArray();
		return new Series(time, Outliers.filter(main), Outliers.filter(other), current, currentSell);
	}

	private static CompletableFuture<JsonElement> get(String url) {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
				.header("User-Agent", "SkyGraph/1.0 (Fabric mod)").build();
		return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(r -> {
			if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
			return JsonParser.parseString(r.body());
		});
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
	}
}
