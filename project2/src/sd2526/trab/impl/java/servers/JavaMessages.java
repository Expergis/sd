package sd2526.trab.impl.java.servers;

import static sd2526.trab.api.java.Result.error;
import static sd2526.trab.api.java.Result.ok;
import static sd2526.trab.api.java.Result.ErrorCode.BAD_REQUEST;
import static sd2526.trab.api.java.Result.ErrorCode.FORBIDDEN;
import static sd2526.trab.api.java.Result.ErrorCode.INTERNAL_ERROR;

import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import sd2526.trab.api.Message;
import sd2526.trab.api.User;
import sd2526.trab.api.java.Messages;
import sd2526.trab.api.java.Result;
import sd2526.trab.api.java.Result.ErrorCode;
import sd2526.trab.impl.api.java.AdminMessages;
import sd2526.trab.impl.db.DB;
import sd2526.trab.impl.discovery.Discovery;
import sd2526.trab.impl.java.clients.Clients;
import sd2526.trab.impl.replication.KafkaResult;
import sd2526.trab.impl.replication.MessageOperationPayloads;
import sd2526.trab.impl.replication.MessagesKafkaReplicator;
import sd2526.trab.impl.replication.Operation;
import sd2526.trab.impl.replication.KafkaResult;
import sd2526.trab.impl.replication.MessageOperationPayloads;
import sd2526.trab.impl.replication.MessagesKafkaReplicator;
import sd2526.trab.impl.replication.Operation;
import sd2526.trab.impl.utils.IP;
import sd2526.trab.impl.utils.JSON;

public class JavaMessages extends JavaBaseService implements Messages, AdminMessages {

	private static final int REMOTE_COMM_DEADLINE = 90000;
	private static final long MESSAGES_CACHE_EXPIRATION = 30000;
	private static final long DIRTY_INBOX_CACHE_EXPIRATION = 10000;
	private static final ExecutorService remoteReplicaCalls = Executors.newCachedThreadPool();

	final JobDispatcher jobs;
	final AtomicLong counter = new AtomicLong(0L);
	private static Logger Log = Logger.getLogger(JavaMessages.class.getName());


	protected final Cache<String, Message> messagesCache = CacheBuilder.newBuilder()
			.expireAfterWrite(Duration.ofMillis(MESSAGES_CACHE_EXPIRATION))
			.build();

	protected final Cache<String, String> gcDeletedMessageCache = CacheBuilder.newBuilder()
			.expireAfterWrite(Duration.ofMillis(DIRTY_INBOX_CACHE_EXPIRATION))
			.removalListener((removed) -> {

				// When triggered, removes any orphaned messages in the database, 
				// i.e. messages that are no longer referenced by any inbox...

				var sqlExpr = """
						SELECT * FROM Message m
							WHERE NOT EXISTS 
								(SELECT 1 FROM InboxEntry e WHERE e.mid = m.id)
						""";

				DB.transaction((hibernate) ->
						hibernate.select(sqlExpr, Message.class)
								.thenWith((orphans) -> hibernate.deleteMany(orphans))
				);
			})
			.build();

	protected JavaMessages() {
		this.jobs = new JobDispatcher();
	}

	private Result<String> decodeStringResult(String json) {
		if (json == null)
			return Result.error(INTERNAL_ERROR);

		var reply = JSON.decode(json, KafkaResult.class);

		if (!reply.ok())
			return Result.error(Result.ErrorCode.valueOf(reply.error()));

		return Result.ok(JSON.decode(reply.value(), String.class));
	}

	private Result<Void> decodeVoidResult(String json) {
		if (json == null)
			return Result.error(INTERNAL_ERROR);

		var reply = JSON.decode(json, KafkaResult.class);

		if (!reply.ok())
			return Result.error(Result.ErrorCode.valueOf(reply.error()));

		return Result.ok();
	}

	@Override
	public Result<String> postMessage(String pwd, Message msg) {
		Log.info(() -> "postMessage : msg = %s\n".formatted(msg));

		if (!replicatedMode)
			return applyPostMessage(pwd, msg, true);

		var rep = MessagesKafkaReplicator.get(this);

		long offset = rep.publish(
				Operation.Type.POST_MESSAGE,
				new MessageOperationPayloads.PostMessage(pwd, msg)
		);

		if (offset < 0)
			return Result.error(INTERNAL_ERROR);

		return decodeStringResult(rep.waitForResult(offset));
	}

	public Result<String> applyPostMessage(String pwd, Message msg, boolean originReplica) {
		return getUser(msg.getSender(), pwd)
				.thenWith(user -> doAsyncPost(user, msg, originReplica));
	}

	@Override
	public Result<Message> getInboxMessage(String name, String mid, String pwd) {
		Log.info(() -> "getInboxMessage : name = %s, mid = %s\n".formatted(name, mid));

		if (badParams(name, mid, pwd))
			return error(BAD_REQUEST);

		return getUser(name, pwd)
				.then(() -> DB.getOne(new InboxEntry(mid, name), InboxEntry.class))
				.then(() -> DB.getOne(mid, Message.class));
	}

	@Override
	public Result<List<String>> getAllInboxMessages(String name, String pwd) {
		Log.info(() -> "getAllInboxMessages : name = %s\n".formatted(name));

		var sqlExpr = "SELECT m.mid FROM InboxEntry m WHERE m.recipient = '%s'".formatted(name);
		return getUser(name, pwd)
				.then(() -> DB.select(sqlExpr, String.class));
	}

	@Override
	public Result<List<String>> searchInbox(String name, String pwd, String query) {
		Log.info(() -> "searchInbox : name = %s, query=%s\n".formatted(name, query));

		if (badParams(name, pwd) || query == null)
			return error(BAD_REQUEST);

		//make name and query safe for SQL
		String safeName = name.replace("'", "''");
		String safeQuery = query.toUpperCase().replace("'", "''")		;

		var sqlExpr = """
				SELECT m.id FROM Message m
				INNER JOIN InboxEntry e
				ON e.mid = m.id 
				AND e.recipient = '%s'
				WHERE (upper(m.subject) LIKE '%%%s%%' OR upper(m.contents) LIKE '%%%s%%')
				""".formatted(safeName, safeQuery, safeQuery);

		return getUser(name, pwd)
				.then(() -> DB.select(sqlExpr, String.class));
	}

	@Override
	public Result<Void> removeInboxMessage(String name, String mid, String pwd) {
		Log.info(() -> "removeInboxMessage : name = %s, mid = %s\n".formatted(name, mid));

		if (!replicatedMode)
			return applyRemoveInboxMessage(name, mid, pwd);

		var rep = MessagesKafkaReplicator.get(this);

		long offset = rep.publish(
				Operation.Type.REMOVE_INBOX_MESSAGE,
				new MessageOperationPayloads.RemoveInboxMessage(name, mid, pwd)
		);

		if (offset < 0)
			return Result.error(INTERNAL_ERROR);

		return decodeVoidResult(rep.waitForResult(offset));
	}

	public Result<Void> applyRemoveInboxMessage(String name, String mid, String pwd) {
		return getUser(name, pwd)
				.then(() -> DB.deleteOne(new InboxEntry(mid, name))).mapToVoid()
				.then(() -> {
					gcDeletedMessageCache.put(mid, mid);
				});
	}

	@Override
	public Result<Void> deleteMessage(String name, String mid, String pwd) {
		Log.info(() -> "deleteMessage : name = %s, mid = %s\n".formatted(name, mid));

		if (!replicatedMode)
			return applyDeleteMessage(name, mid, pwd, true);

		var rep = MessagesKafkaReplicator.get(this);

		long offset = rep.publish(
				Operation.Type.DELETE_MESSAGE,
				new MessageOperationPayloads.DeleteMessage(name, mid, pwd)
		);

		if (offset < 0)
			return Result.error(INTERNAL_ERROR);

		return decodeVoidResult(rep.waitForResult(offset));
	}

	public Result<Void> applyDeleteMessage(String name, String mid, String pwd, boolean originReplica) {
		return getUser(name, pwd)
				.then(() -> getCachedMessage(mid))
				.thenWith(msg -> name.equals(getName(msg.senderAddress())) ? ok(msg) : error(FORBIDDEN))
				.thenWith((msg) -> doAsyncDelete(msg, originReplica));
	}


	protected Result<User> getUser(String user, String pwd) {
		try {
			var name = user.split("@", 2)[0];
			return Clients.UsersClient.get().getUser(name, pwd);
		} catch (Exception x) {
			x.printStackTrace();
			return Result.error(INTERNAL_ERROR);
		}
	}

	protected Result<Set<String>> checkUsers(Collection<String> addresses) {
		return Clients.AdminUsersClient.get().checkUsers(addresses);
	}

	private void deliverToKnownLocalRecipients(Collection<String> addresses, Message msg) {
		Log.info(() -> "deliverToKnownLocalRecipients : local known addresses = %s, msg = %s\n".formatted(addresses, msg));

		storeMessageIfMissing(msg);

		for (var address : addresses) {
			var entry = new InboxEntry(msg.getId(), getName(address));

			DB.getOne(entry, InboxEntry.class)
					.orElse(() -> DB.persistOne(entry));
		}
	}

	private void reportUnknownLocalRecipients(Collection<String> addresses, Message msg) {
		Log.info(() -> "reportUnknownLocalRecipients : unknown addresses = %s, msg = %s\n".formatted(addresses, msg));

		var senderDomain = super.getDomain(msg.senderAddress());

		try {
			for (var recipientAddress : addresses) {
				var errorMsg = msg.cloneWithUserNotFound(recipientAddress);
				if (super.isLocalDomain(senderDomain)) {
					DB.transaction((hibernate) -> {
						hibernate.persistOne(new InboxEntry(errorMsg.getId(), msg.senderName()));
						hibernate.persistOne(errorMsg);
						return ok();
					});
				} else doAsyncRemotePost(senderDomain, errorMsg);
			}
		} catch (Exception x) {
			x.printStackTrace();
		}
	}

	private Result<Void> postToLocalInboxes(Collection<String> addresses, Message msg) {
		Log.info(() -> "postToLocalInboxes : localRecipients = %s, msg = %s\n".formatted(addresses, msg));

		return checkUsers(addresses)
				.thenWith(unknownAddresses -> {

					var knownAddresses = new HashSet<>(addresses);
					knownAddresses.removeAll(unknownAddresses);

					if (knownAddresses.size() > 0)
						deliverToKnownLocalRecipients(knownAddresses, msg);

					if (unknownAddresses.size() > 0)
						reportUnknownLocalRecipients(unknownAddresses, msg);

					return ok();
				});
	}

	@Override
	public Result<Void> remotePostMessage(Message msg) {
		Log.info(() -> "postRemoteMessage : msg = %s\n".formatted(msg));

		if (!replicatedMode)
			return applyRemotePostMessage(msg);

		var rep = MessagesKafkaReplicator.get(this);

		long offset = rep.publish(
				Operation.Type.REMOTE_POST_MESSAGE,
				new MessageOperationPayloads.RemotePostMessage(msg)
		);

		if (offset < 0)
			return Result.error(INTERNAL_ERROR);

		return decodeVoidResult(rep.waitForResult(offset));
	}

	public Result<Void> applyRemotePostMessage(Message msg) {
		var localAddresses = getLocalRecipientAddresses(msg);
		return postToLocalInboxes(localAddresses, msg);
	}

	private Result<Void> deleteFromLocalInbox(String mid) {
		Log.info(() -> "deleteFromLocalInbox : mid = %s\n".formatted(mid));

		var safeMid = mid.replace("'", "''");
		var sql = "SELECT * FROM InboxEntry e WHERE e.mid = '%s'".formatted(safeMid);

		return DB.transaction(hibernate -> {

			hibernate.getOne(mid, Message.class)
					.thenWith(msg -> hibernate.deleteOne(msg));

			return hibernate.select(sql, InboxEntry.class)
					.thenWith((entries) -> hibernate.deleteMany(entries));
		});
	}

	@Override
	public Result<Void> remoteDeleteMessage(String mid) {
		Log.info(() -> "remoteDeleteMessage : mid = %s\n".formatted(mid));

		if (!replicatedMode)
			return applyRemoteDeleteMessage(mid);

		var rep = MessagesKafkaReplicator.get(this);

		long offset = rep.publish(
				Operation.Type.REMOTE_DELETE_MESSAGE,
				new MessageOperationPayloads.RemoteDeleteMessage(mid)
		);

		if (offset < 0)
			return Result.error(INTERNAL_ERROR);

		return decodeVoidResult(rep.waitForResult(offset));
	}

	public Result<Void> applyRemoteDeleteMessage(String mid) {
		return deleteFromLocalInbox(mid);
	}

	protected Result<Message> getCachedMessage(String mid) {
		var msg = messagesCache.getIfPresent(mid);
		if (msg != null)
			return ok(msg);

		//message not found in cache? check database
		return DB.getOne(mid, Message.class)
				.thenWith(m -> {
					messagesCache.put(mid, m);
					return ok(m);
				});
	}
	protected Result<Message> getCachedMessageByOriginId(String originId) {
		var msg = messagesCache.getIfPresent(originId);
		return msg != null ? ok( msg ) : error( FORBIDDEN );
	}

	public final class JobDispatcher {

		private final ConcurrentHashMap<String, ExecutorService> executors = new ConcurrentHashMap<>();

		public void submit(String domain, Runnable job) {
			ExecutorService executor = executors.computeIfAbsent(
					domain,
					d -> Executors.newSingleThreadExecutor(r -> {
						Thread t = new Thread(r);
						t.setUncaughtExceptionHandler((thr, ex) -> {
							ex.printStackTrace();
						});
						return t;
					})
			);
			executor.submit(job);
		}
	}

	public Result<String> doAsyncPost(User sender, Message msg, boolean originReplica) { // Changed signature
		Result<Message> cacheCheck;
    
		// FIX: Lock the check-and-insert step to handle concurrent posts safely
		synchronized (messagesCache) {
			cacheCheck = getCachedMessageByOriginId(msg.originId());
			
			if (!cacheCheck.isOK()) {
				// It's a brand new message! Reserve the sequence ID and cache it immediately
				msg.setId("%s+%04d".formatted(THIS_DOMAIN, counter.incrementAndGet()));
				
				// Put a copy into the cache to immediately block any racing duplicate threads
				messagesCache.put(msg.originId(), new Message(msg)); 
			}
		}

		return cacheCheck.mapValue(Message::getId).orElse(() -> {


			msg.setId("%s+%04d".formatted(THIS_DOMAIN, counter.incrementAndGet()));

			messagesCache.put(msg.originId(), new Message(msg)); // For ensuring idempotency...

			msg.setSender("%s <%s@%s>".formatted(sender.getDisplayName(), sender.getName(), sender.getDomain()));

			storeMessageIfMissing(msg);
			messagesCache.put(msg.getId(), msg); // For enabling delete of messages...

			var localAdresses = getLocalRecipientAddresses(msg);
			var remoteAddresses = getRemoteRecipientAddresses(msg);

			System.out.println("Local Recipients:" + localAdresses);
			System.out.println("Remote Recipients:" + remoteAddresses);

			if (localAdresses.size() > 0)
				postToLocalInboxes(localAdresses, msg);

			if (remoteAddresses.size() > 0 && originReplica) { // Added originReplica check

				var remoteTargets = remoteAddresses.stream().collect(
						Collectors.groupingBy(super::getDomain, Collectors.mapping(address -> address, Collectors.toSet())));

				for (var e : remoteTargets.entrySet()) {
					var domain = e.getKey();
					var domainRecipientAddressess = e.getValue();

					jobs.submit(domain, () -> {
						var res = super.reTry(() -> remotePostToAnyReplica(domain, msg), REMOTE_COMM_DEADLINE);
						if (res.error() == ErrorCode.TIMEOUT) {
							for (var address : domainRecipientAddressess)
								postToLocalInboxes(Set.of(msg.senderAddress()), msg.cloneWithTimeout(address));
						}
					});

				}
			}
			return Result.ok(msg.getId());
		});
	}

	public Result<Void> doAsyncDelete(Message msg, boolean originReplica) { // Changed signature
		var domains = msg.getDestination().stream().map(r -> r.split("@")[1]).collect(Collectors.toSet());
		for (var domain : domains)
			if (domain.equals(IP.domain()))
				deleteFromLocalInbox(msg.getId());
			else if (originReplica) // Added originReplica check
				jobs.submit(domain, () -> {
					super.reTry(() -> remoteDeleteToAnyReplica(domain, msg.getId()), REMOTE_COMM_DEADLINE);
				});
		return Result.ok();
	}

	public void doAsyncRemotePost(String remoteDomain, Message msg) {
		Log.info(() -> "\nenqueueRemotePost : remoteDomain=%s, msg = %s\n".formatted(remoteDomain, msg));
		jobs.submit(remoteDomain, () -> {
			super.reTry(() -> remotePostToAnyReplica(remoteDomain, msg), REMOTE_COMM_DEADLINE);
		});
	}

	private Result<Void> storeMessageIfMissing(Message msg) {
		return DB.getOne(msg.getId(), Message.class)
				.mapToVoid()
				.orElse(() -> DB.persistOne(msg).mapToVoid());
	}

	private Result<Void> remoteDeleteToAnyReplica(String domain, String mid) {
		URI[] uris = Discovery.getInstance().knownUrisOf(Messages.SERVICE_NAME + "@" + domain, 1);

		if (uris == null || uris.length == 0)
			return Result.error(ErrorCode.TIMEOUT);

		Arrays.sort(uris, Comparator.comparing(uri -> uri.getHost().contains("messages0.")));

		Log.info(() -> "remoteDeleteToAnyReplica: domain=" + domain + ", uris=" + Arrays.toString(uris)
				+ ", mid=" + mid);

		var futures = Arrays.stream(uris)
				.map(uri -> CompletableFuture.supplyAsync(() -> {
					try {
						Log.info(() -> "remoteDeleteToAnyReplica: trying " + uri + ", mid=" + mid);

						var res = Clients.AdminMessagesClient.get(uri).remoteDeleteMessage(mid);

						Log.info(() -> "remoteDeleteToAnyReplica: result from " + uri + ", mid=" + mid
								+ " -> " + res.error());

						return res;
					} catch (Exception e) {
						Log.info(() -> "remoteDeleteToAnyReplica: exception from " + uri + ", mid=" + mid
								+ " -> " + e);
						return Result.<Void>error(ErrorCode.TIMEOUT);
					}
				}, remoteReplicaCalls))
				.toList();

		long deadline = System.currentTimeMillis() + REMOTE_COMM_DEADLINE;

		while (System.currentTimeMillis() < deadline) {
			for (var f : futures) {
				if (f.isDone()) {
					try {
						var res = f.get();

						if (res.isOK()) {
							Log.info(() -> "remoteDeleteToAnyReplica: success, mid=" + mid);
							return res;
						}
					} catch (Exception ignored) {
					}
				}
			}

			try {
				Thread.sleep(50);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return Result.error(ErrorCode.TIMEOUT);
			}
		}

		Log.info(() -> "remoteDeleteToAnyReplica: timeout, mid=" + mid);
		return Result.error(ErrorCode.TIMEOUT);
	}

	private Result<Void> remotePostToAnyReplica(String domain, Message msg) {
		URI[] uris = Discovery.getInstance().knownUrisOf(Messages.SERVICE_NAME + "@" + domain, 1);

		if (uris == null || uris.length == 0)
			return Result.error(ErrorCode.TIMEOUT);

		/*
		 * Important:
		 * Put messages0 last. In 116a, messages0.ourorg0 is the dead primary.
		 * This is not the full solution by itself, but it helps even before
		 * concurrent calls finish.
		 */
		Arrays.sort(uris, Comparator.comparing(uri -> uri.getHost().contains("messages0.")));

		Log.info(() -> "remotePostToAnyReplica: domain=" + domain + ", uris=" + Arrays.toString(uris)
				+ ", mid=" + msg.getId());

		var futures = Arrays.stream(uris)
				.map(uri -> CompletableFuture.supplyAsync(() -> {
					try {
						Log.info(() -> "remotePostToAnyReplica: trying " + uri + ", mid=" + msg.getId());

						var res = Clients.AdminMessagesClient.get(uri).remotePostMessage(msg);

						Log.info(() -> "remotePostToAnyReplica: result from " + uri + ", mid=" + msg.getId()
								+ " -> " + res.error());

						return res;
					} catch (Exception e) {
						Log.info(() -> "remotePostToAnyReplica: exception from " + uri + ", mid=" + msg.getId()
								+ " -> " + e);
						return Result.<Void>error(ErrorCode.TIMEOUT);
					}
				}, remoteReplicaCalls))
				.toList();

		long deadline = System.currentTimeMillis() + REMOTE_COMM_DEADLINE;

		while (System.currentTimeMillis() < deadline) {
			for (var f : futures) {
				if (f.isDone()) {
					try {
						var res = f.get();

						if (res.isOK()) {
							Log.info(() -> "remotePostToAnyReplica: success, mid=" + msg.getId());
							return res;
						}
					} catch (Exception ignored) {
					}
				}
			}

			try {
				Thread.sleep(50);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return Result.error(ErrorCode.TIMEOUT);
			}
		}

		Log.info(() -> "remotePostToAnyReplica: timeout, mid=" + msg.getId());
		return Result.error(ErrorCode.TIMEOUT);
	}

	@Override
	public Result<Void> remoteDeleteUserInbox(String name) {
		Log.info(() -> "remoteDeleteUserInbox : name = %s\n".formatted(name));

		if (!replicatedMode)
			return applyRemoteDeleteUserInbox(name);

		var rep = MessagesKafkaReplicator.get(this);

		long offset = rep.publish(
				Operation.Type.REMOTE_DELETE_USER_INBOX,
				new MessageOperationPayloads.RemoteDeleteUserInbox(name)
		);

		if (offset < 0)
			return Result.error(INTERNAL_ERROR);

		return decodeVoidResult(rep.waitForResult(offset));
	}

	public Result<Void> applyRemoteDeleteUserInbox(String name) {
		var sqlExpr = "SELECT * FROM InboxEntry e WHERE e.recipient = '%s'".formatted(name);

		return DB.transaction(hibernate -> hibernate.select(sqlExpr, InboxEntry.class)
                .thenWith((entries) -> {
                    hibernate.deleteMany(entries);
                    for (var e : entries)
                        gcDeletedMessageCache.put(e.mid, e.mid);

                    return ok();
                }));

	}


	private List<String> getLocalRecipientAddresses(Message msg) {
		return msg.getDestination().stream().filter(super::isLocalAddress).toList();
	}

	private Set<String> getRemoteRecipientAddresses(Message msg) {
		return msg.getDestination().stream().filter(Predicate.not(super::isLocalAddress)).collect(Collectors.toSet());
	}


	static JavaMessages instance;
	static boolean replicatedMode = false;

	public static boolean isReplicatedMode() {
		return replicatedMode;
	}

	public static synchronized JavaMessages getInstance() {
		return getInstance(false); //default: doesn't use replication
	}

	public static synchronized JavaMessages getInstance(boolean replicated) {
		if (instance == null) {
			instance = new JavaMessages();
			replicatedMode = replicated;

			if (replicated)
				MessagesKafkaReplicator.get(instance);
		}
		return instance;
	}
}

