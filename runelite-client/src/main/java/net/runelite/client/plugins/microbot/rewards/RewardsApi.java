package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.runelite.client.plugins.microbot.alerts.ClientLinkToken;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class RewardsApi
{
	public static final String SOURCE = "client";
	static final int CONTRACT_VERSION = 2;
	static final int CONNECT_SECONDS = 8;
	static final int READ_SECONDS = 12;
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

	interface Transport
	{
		Answer exchange(String method, String url, Map<String, String> headers, String body) throws IOException;
	}

	static final class Answer
	{
		final int code;
		final String body;
		final String retryAfter;

		Answer(int code, String body, String retryAfter)
		{
			this.code = code;
			this.body = body;
			this.retryAfter = retryAfter;
		}
	}

	static final class Failure extends IOException
	{
		final int code;
		final long retryAfterSeconds;
		final String errorCode;

		Failure(int code, long retryAfterSeconds, String errorCode, String message)
		{
			super(message);
			this.code = code;
			this.retryAfterSeconds = retryAfterSeconds;
			this.errorCode = errorCode;
		}
	}

	private final Supplier<Optional<String>> token;
	private final String base;
	private final Transport transport;
	private final String appVersion;

	RewardsApi(Supplier<Optional<String>> token, String apiUrl, Transport transport, String appVersion)
	{
		this.token = token;
		String trimmed = apiUrl == null ? "" : apiUrl.trim();
		while (trimmed.endsWith("/"))
		{
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		this.base = trimmed + "/rewards";
		this.transport = transport;
		this.appVersion = appVersion;
	}

	static RewardsApi create(ClientLinkToken linkToken, String apiUrl, OkHttpClient http, String appVersion)
	{
		OkHttpClient tuned = http.newBuilder()
			.connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
			.readTimeout(READ_SECONDS, TimeUnit.SECONDS)
			.followRedirects(false)
			.followSslRedirects(false)
			.build();
		return new RewardsApi(linkToken::get, apiUrl, (method, url, headers, body) -> okhttp(tuned, method, url, headers, body), appVersion);
	}

	String url(String path)
	{
		return base + path;
	}

	boolean signedIn()
	{
		return token().isPresent();
	}

	String tokenOwner()
	{
		return token().map(t -> RewardsKeys.sha256Hex(t).substring(0, 16)).orElse(null);
	}

	private Optional<String> token()
	{
		Optional<String> current = token.get();
		return current == null ? Optional.empty() : current.filter(t -> !t.isEmpty());
	}

	JsonObject state() throws IOException
	{
		return call("GET", "/state", null);
	}

	JsonObject events(List<RewardsOutbox.Event> events, Instant sentAt) throws IOException
	{
		JsonObject body = new JsonObject();
		body.addProperty("v", CONTRACT_VERSION);
		body.addProperty("appVersion", appVersion);
		body.addProperty("sentAt", sentAt.toString());
		JsonArray list = new JsonArray();
		for (RewardsOutbox.Event event : events)
		{
			list.add(event.toJson());
		}
		body.add("events", list);
		return call("POST", "/events", body.toString());
	}

	JsonObject ack(Collection<String> ids) throws IOException
	{
		JsonObject body = new JsonObject();
		JsonArray list = new JsonArray();
		ids.forEach(list::add);
		body.add("ids", list);
		return call("POST", "/celebrations/ack", body.toString());
	}

	JsonObject openChest(String id) throws IOException
	{
		JsonObject body = new JsonObject();
		body.addProperty("source", SOURCE);
		return call("POST", "/chests/" + RewardsKeys.pathSegment(id) + "/open", body.toString());
	}

	JsonObject odds() throws IOException
	{
		return call("GET", "/odds", null);
	}

	JsonObject repair() throws IOException
	{
		JsonObject body = new JsonObject();
		body.addProperty("method", "prisms");
		return call("POST", "/streak/repair", body.toString());
	}

	JsonObject settings(JsonObject changes) throws IOException
	{
		return call("PUT", "/settings", changes.toString());
	}

	JsonObject league() throws IOException
	{
		return call("GET", "/league", null);
	}

	JsonObject friends() throws IOException
	{
		return call("GET", "/friends", null);
	}

	JsonObject fuel(String idempotencyKey) throws IOException
	{
		JsonObject body = new JsonObject();
		body.addProperty("idempotencyKey", idempotencyKey);
		return call("POST", "/community/fuel", body.toString());
	}

	private JsonObject call(String method, String path, String body) throws IOException
	{
		Optional<String> current = token();
		if (!current.isPresent())
		{
			throw new Failure(0, 0, "signed_out", "not signed in");
		}
		Answer answer = transport.exchange(method, url(path), Map.of(ClientLinkToken.HEADER, current.get()), body);
		if (answer.code == 429)
		{
			throw new Failure(429, retryAfter(answer.retryAfter), "rate_limited", "rate limited");
		}
		if (answer.code >= 400)
		{
			throw new Failure(answer.code, 0, errorCode(answer.body), method + " " + path + " answered " + answer.code);
		}
		if (answer.code >= 300)
		{
			throw new Failure(answer.code, 0, null, method + " " + path + " was redirected");
		}
		try
		{
			JsonElement parsed = new JsonParser().parse(answer.body == null || answer.body.isEmpty() ? "{}" : answer.body);
			return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
		}
		catch (JsonSyntaxException | IllegalStateException e)
		{
			throw new IOException("unreadable rewards answer", e);
		}
	}

	static long retryAfter(String header)
	{
		if (header == null)
		{
			return 60;
		}
		try
		{
			return Math.max(1, Math.min(3600, Long.parseLong(header.trim())));
		}
		catch (NumberFormatException e)
		{
			return 60;
		}
	}

	static String errorCode(String body)
	{
		try
		{
			JsonElement parsed = new JsonParser().parse(body == null ? "" : body);
			return parsed.isJsonObject() ? RewardsState.text(parsed.getAsJsonObject(), "code") : null;
		}
		catch (JsonSyntaxException | IllegalStateException e)
		{
			return null;
		}
	}

	static Answer okhttp(OkHttpClient http, String method, String url, Map<String, String> headers, String body) throws IOException
	{
		Request.Builder request = new Request.Builder().url(url).header("Accept", "application/json");
		headers.forEach(request::header);
		request.method(method, body == null ? null : RequestBody.create(JSON, body));
		try (Response response = http.newCall(request.build()).execute())
		{
			ResponseBody responseBody = response.body();
			return new Answer(response.code(), responseBody == null ? "" : responseBody.string(), response.header("Retry-After"));
		}
	}
}
