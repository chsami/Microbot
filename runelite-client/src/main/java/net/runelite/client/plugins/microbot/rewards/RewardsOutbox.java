package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

final class RewardsOutbox
{
	static final int MAX_EVENTS = 200;
	static final int BATCH = 50;
	static final String FILE = "rewards-outbox.json";

	static final class Event
	{
		final String key;
		final String type;
		final JsonObject payload;
		final Instant occurredAt;
		final String tz;

		Event(String key, String type, JsonObject payload, Instant occurredAt, String tz)
		{
			this.key = key;
			this.type = type;
			this.payload = payload == null ? new JsonObject() : payload;
			this.occurredAt = occurredAt;
			this.tz = tz;
		}

		JsonObject toJson()
		{
			JsonObject o = new JsonObject();
			o.addProperty("idempotencyKey", key);
			o.addProperty("source", RewardsApi.SOURCE);
			o.addProperty("type", type);
			o.add("payload", payload.deepCopy());
			o.addProperty("occurredAt", occurredAt.toString());
			if (tz == null)
			{
				o.add("tz", com.google.gson.JsonNull.INSTANCE);
			}
			else
			{
				o.addProperty("tz", tz);
			}
			return o;
		}

		static Event fromJson(JsonObject o)
		{
			String key = RewardsState.text(o, "idempotencyKey");
			String type = RewardsState.text(o, "type");
			Instant at = RewardsState.instant(RewardsState.text(o, "occurredAt"));
			if (key == null || type == null || at == null)
			{
				return null;
			}
			return new Event(key, type, RewardsState.object(o, "payload"), at, RewardsState.text(o, "tz"));
		}
	}

	static final long LOCK_MILLIS = 2000;

	private final Path file;
	private final List<Event> events = new ArrayList<>();
	private String owner;
	private String checkinDay;
	private boolean dirty;

	RewardsOutbox(Path file)
	{
		this.file = file;
	}

	synchronized void load()
	{
		locked(() -> null);
	}

	private void read()
	{
		events.clear();
		owner = null;
		checkinDay = null;
		if (file == null || !Files.isRegularFile(file))
		{
			return;
		}
		try
		{
			JsonElement parsed = new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
			if (!parsed.isJsonObject())
			{
				return;
			}
			JsonObject root = parsed.getAsJsonObject();
			owner = RewardsState.text(root, "owner");
			checkinDay = RewardsState.text(root, "checkinDay");
			for (JsonObject item : RewardsState.objects(root, "events"))
			{
				Event event = Event.fromJson(item);
				if (event != null && events.size() < MAX_EVENTS)
				{
					events.add(event);
				}
			}
		}
		catch (IOException | RuntimeException e)
		{
			events.clear();
		}
	}

	private <T> T locked(Supplier<T> change)
	{
		if (file == null)
		{
			return change.get();
		}
		try
		{
			Files.createDirectories(file.getParent());
		}
		catch (IOException | RuntimeException ignored)
		{
		}
		try (FileChannel channel = FileChannel.open(file.resolveSibling(file.getFileName() + ".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
			FileLock lock = lock(channel))
		{
			read();
			dirty = false;
			T result = change.get();
			if (dirty)
			{
				write();
			}
			return result;
		}
		catch (IOException | RuntimeException e)
		{
			dirty = false;
			T result = change.get();
			if (dirty)
			{
				write();
			}
			return result;
		}
	}

	private static FileLock lock(FileChannel channel) throws IOException
	{
		long until = System.nanoTime() + LOCK_MILLIS * 1_000_000L;
		while (true)
		{
			try
			{
				FileLock lock = channel.tryLock();
				if (lock != null)
				{
					return lock;
				}
			}
			catch (OverlappingFileLockException ignored)
			{
			}
			if (System.nanoTime() - until > 0)
			{
				throw new IOException("rewards outbox is locked");
			}
			try
			{
				Thread.sleep(25);
			}
			catch (InterruptedException e)
			{
				Thread.currentThread().interrupt();
				throw new IOException("interrupted", e);
			}
		}
	}

	synchronized boolean owner(String current)
	{
		if (current == null)
		{
			return false;
		}
		return locked(() ->
		{
			if (owner != null && !owner.equals(current))
			{
				events.clear();
				checkinDay = null;
				owner = current;
				dirty = true;
				return true;
			}
			if (owner == null)
			{
				owner = current;
				dirty = true;
			}
			return false;
		});
	}

	synchronized boolean add(Event event)
	{
		if (!RewardsKeys.valid(event.key))
		{
			return false;
		}
		return locked(() -> put(event));
	}

	private boolean put(Event event)
	{
		for (Event queued : events)
		{
			if (same(queued, event))
			{
				return false;
			}
		}
		if (events.size() >= MAX_EVENTS)
		{
			events.remove(0);
		}
		events.add(event);
		dirty = true;
		return true;
	}

	private static boolean same(Event a, Event b)
	{
		if (!a.key.equals(b.key))
		{
			return false;
		}
		return !RewardsKeys.dayScoped(a.key) || day(a).equals(day(b));
	}

	static LocalDate day(Event e)
	{
		ZoneId zone;
		try
		{
			zone = e.tz == null ? ZoneId.systemDefault() : ZoneId.of(e.tz);
		}
		catch (RuntimeException bad)
		{
			zone = ZoneId.systemDefault();
		}
		return e.occurredAt.atZone(zone).toLocalDate();
	}

	synchronized boolean checkin(LocalDate today, Instant now, String tz)
	{
		String day = today.toString();
		if (day.equals(checkinDay))
		{
			return false;
		}
		return locked(() ->
		{
			if (day.equals(checkinDay))
			{
				return false;
			}
			checkinDay = day;
			dirty = true;
			return put(new Event(RewardsKeys.CHECKIN, "checkin", new JsonObject(), now, tz));
		});
	}

	synchronized boolean checkedIn(LocalDate today)
	{
		return today.toString().equals(checkinDay);
	}

	synchronized List<Event> batch()
	{
		return locked(() -> Collections.unmodifiableList(new ArrayList<>(events.subList(0, Math.min(BATCH, events.size())))));
	}

	synchronized void settled(List<Event> sent, Set<String> keys)
	{
		locked(() ->
		{
			if (events.removeIf(e -> keys.contains(e.key) && sent.stream().anyMatch(s -> s.key.equals(e.key) && s.occurredAt.equals(e.occurredAt))))
			{
				dirty = true;
			}
			return null;
		});
	}

	synchronized int size()
	{
		return events.size();
	}

	synchronized List<String> keys()
	{
		List<String> keys = new ArrayList<>();
		for (Event e : events)
		{
			keys.add(e.key);
		}
		return keys;
	}

	private void write()
	{
		dirty = false;
		JsonObject root = new JsonObject();
		if (owner != null)
		{
			root.addProperty("owner", owner);
		}
		if (checkinDay != null)
		{
			root.addProperty("checkinDay", checkinDay);
		}
		JsonArray list = new JsonArray();
		for (Event e : events)
		{
			list.add(e.toJson());
		}
		root.add("events", list);
		try
		{
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + "." + ProcessHandle.current().pid() + ".tmp");
			Files.write(temp, root.toString().getBytes(StandardCharsets.UTF_8));
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (IOException | RuntimeException e)
		{
			try
			{
				Files.write(file, root.toString().getBytes(StandardCharsets.UTF_8));
			}
			catch (IOException | RuntimeException ignored)
			{
			}
		}
	}
}
