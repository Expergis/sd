package sd2526.trab.impl.external;

import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import com.github.scribejava.core.model.OAuthRequest;
import com.github.scribejava.core.model.Response;
import com.github.scribejava.core.model.Verb;
import com.github.scribejava.core.oauth.OAuth20Service;

import sd2526.trab.api.Message;
import sd2526.trab.api.User;
import sd2526.trab.api.java.Messages;
import sd2526.trab.api.java.Result;

import static sd2526.trab.api.java.Result.ErrorCode.INTERNAL_ERROR;

import sd2526.trab.impl.external.zoho.ZohoServiceFactory;
import sd2526.trab.impl.external.zoho.ZohoTokenManager;
import sd2526.trab.impl.external.zoho.msgs.*;

import sd2526.trab.impl.java.clients.Clients;
import sd2526.trab.impl.utils.IP;
import sd2526.trab.impl.utils.JSON;

import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ConcurrentHashMap;

import sd2526.trab.api.java.Result.ErrorCode;
import sd2526.trab.impl.api.java.AdminMessages;

import java.util.logging.Logger;

public class Zoho implements Messages, AdminMessages {

    private static final Logger Log = Logger.getLogger(Zoho.class.getName());

    static final String MAIL_API_BASE = "https://mail.zoho.eu/api";

    // Standardized constants: NO trailing slashes to prevent 404 routing errors
    private static final String ACCOUNTS = "/accounts";
    private static final String FOLDERS = "/folders";
    private static final String MESSAGES = "/messages";

    private static final int MESSAGE_LIMIT = 200; 
    private static final int REMOTE_COMM_DEADLINE = 90000;

    static String CLIENT_ID;
    static String CLIENT_SECRET;
    static String REFRESH_TOKEN;

    protected final static String THIS_DOMAIN = IP.domain();
    protected final static String AT_THIS_DOMAIN = '@' + THIS_DOMAIN ;

    final OAuth20Service service;
    final ZohoTokenManager tokenManager;
    final JobDispatcher jobs;

    static Zoho instance;

    final Map<String, String> localIdToZohoId = new ConcurrentHashMap<>();
    final Map<String, Entry<String, String>> zohoIdToLocalIdMap = new ConcurrentHashMap<>();
    final Map<String, String> originIdToLocalId = new ConcurrentHashMap<>();

    private Zoho() {
        Log.info("[ZOHO-INIT] Constructing Zoho instance...\n");
        this.service = ZohoServiceFactory.buildService(CLIENT_ID, CLIENT_SECRET);
        this.tokenManager = new ZohoTokenManager(service, REFRESH_TOKEN);
        this.jobs = new JobDispatcher();
    }

    synchronized public static Zoho initialize(String clientId, String clientSecret, String refreshToken) {
        CLIENT_ID = clientId;
        CLIENT_SECRET = clientSecret;
        REFRESH_TOKEN = refreshToken;
        return getInstance();
    }

    synchronized public static Zoho getInstance() {
        
        if (instance == null) {
            instance = new Zoho();
        }
        return instance;
    }

    protected boolean badParams(Object... params) {
        for (Object p : params) {
            if (p == null) return true;
            if (p instanceof String && ((String) p).trim().isEmpty()) return true;
        }
        return false;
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

    public final class JobDispatcher {

        private final ConcurrentHashMap<String, ExecutorService> executors = new ConcurrentHashMap<>();

        public void submit(String domain, Runnable job) {
            ExecutorService executor = executors.computeIfAbsent(
                domain,
                d -> Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r);
                    t.setUncaughtExceptionHandler((thr, ex) -> {
                        Log.severe("JobDispatcher error: " + ex.getMessage());
                        ex.printStackTrace();
                    });
                    return t;
                })
            );
            executor.submit( job );
        }
    }

    protected <T> Result<T> reTry(Supplier<Result<T>> func, int deadline ) {
        Result<T> res;
        long T0 = System.currentTimeMillis();
        
        do {
            res = func.get();
        } while( res.error() == ErrorCode.TIMEOUT && (System.currentTimeMillis()-T0) < deadline);

        return res;
    }

    private static String zohoIdToLocalId(String zohoId) {
        return instance.zohoIdToLocalIdMap.getOrDefault(zohoId, new SimpleEntry<>(zohoId, null)).getKey();
    }
    private static String zohoIdToFolderId(String zohoId) {
        return instance.zohoIdToLocalIdMap.getOrDefault(zohoId, new SimpleEntry<>(zohoId, null)).getValue();
    }

    public ZohoAccount getAccount() throws Exception {
        // Fixes trailing slash -> produces https://mail.zoho.eu/api/accounts
        String url = MAIL_API_BASE + ACCOUNTS; 
        Log.info("[ZOHO-API] Fetching account info from: " + url +"\n");
        OAuthRequest request = new OAuthRequest(Verb.GET, url);

        String token = tokenManager.getValidAccessToken();
        request.addHeader("Authorization", "Zoho-oauthtoken " + token);
        request.addHeader("Accept", "application/json");
        request.addHeader("Content-Type", "application/json");

        try (Response response = service.execute(request)) {
            Log.info("[ZOHO-API] getAccount response code: " + response.getCode() +"\n");
            if (response.isSuccessful()) {
                String body = response.getBody();
                var data = JSON.decode(body, ZohoAccountReply.class).data();
                if (data == null || data.isEmpty()) {
                    return null;
                }
                return data.get(0);
            } else {
                Log.severe("[ZOHO-ERROR] getAccount HTTP Error: " + response.getCode() + " / " + response.getBody());
                return null;
            }
        }
    }

    public String getAccessToken() throws Exception {
        return tokenManager.getValidAccessToken();
    }

    class ZohoMessageMapper {
        static ZohoMessage toZohoPayload(Message message, String targetEmail) {
            String jsonBody = JSON.encode(message);
            //we send the message to ourselves
            return new ZohoMessage(
                null, // messageId (null for sending) 
                targetEmail, // fromAddress (the single zoho account)
                targetEmail, // toAddress (the single zoho account)
                message.getSubject(), // subject (keep it readable in Zoho UI)
                jsonBody, // content (JSON payload)
                null,
                null 
            );
        }

        static Message toMessage(ZohoMessage zohoMessage) {
            if (zohoMessage == null) {
                return null;
            }
            
            Message msg = null;
            String content = zohoMessage.content();
            if (content != null) {
                // Strips HTML wrapper (e.g., <div>...</div>) added by Zoho /content endpoint
                if (content.startsWith("<div>") && content.endsWith("</div>")) {
                    content = content.substring(5, content.length() - 6);
                }
                try {
                    msg = JSON.decode(content, Message.class);
                } catch (Exception e) {
                    // Log warning if decoding fails
                    Log.warning("Failed to decode message content: " + content);
                }
            }

            // Fallback: extract ID from summary if content is missing or invalid (common in list view)
            if (msg == null && zohoMessage.summary() != null) {
                String summary = zohoMessage.summary();
                // Summary is HTML escaped: &quot;id&quot;:&quot;ourorg0+0001&quot;
                int idIdx = summary.indexOf("&quot;id&quot;:&quot;");
                if (idIdx != -1) {
                    int start = idIdx + "&quot;id&quot;:&quot;".length();
                    int end = summary.indexOf("&quot;", start);
                    if (end != -1) {
                        String id = summary.substring(start, end);
                        msg = new Message();
                        msg.setId(id);
                    }
                }
            }

            if (msg != null && zohoMessage.messageId() != null) {
                String localId = msg.getId();
                String zohoId = zohoMessage.messageId();
                // Only update folderId if it's actually provided in this response
                if (zohoMessage.folderId() != null) {
                    instance.zohoIdToLocalIdMap.put(zohoId, new SimpleEntry<>(localId, zohoMessage.folderId()));
                }
                instance.localIdToZohoId.put(localId, zohoId);

                msg.setId(zohoIdToLocalId(zohoId));
            }
            return msg;
        }

        static List<Message> parseMessages(String body) {
            var reply = JSON.decode(body, ZohoMessageReply.class);
            if (reply == null || reply.data() == null) return Collections.emptyList();
            return reply.data().stream()
                .map(ZohoMessageMapper::toMessage)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toList());
        }

        static Message parseSingleMessage(String body) {
            var reply = JSON.decode(body, ZohoSingleMessageReply.class);
            if (reply == null || reply.data() == null) return null;
            return toMessage(reply.data());
        }
    }

    @Override
    public Result<String> postMessage(String pwd, Message msg) {
        if (badParams(pwd, msg)) return Result.error(ErrorCode.BAD_REQUEST);
        return getUser(msg.getSender(), pwd).thenWith(user -> doPostMessage(user, msg));
    }

    protected Result<String> doPostMessage(User sender, Message msg) {
        try {
            Log.info("[ZOHO-POST] Attempting to post message: " + msg + "\n");

            // Idempotency check
            String originId = msg.originId();
            String cachedId = originIdToLocalId.get(originId);
            if (cachedId != null) {
                Log.info("[ZOHO-POST] Returning cached ID: " + cachedId + "\n");
                return Result.ok(cachedId);
            }

            if (msg.getId() == null) {
                msg.setId(java.util.UUID.randomUUID().toString());
            }

            if (sender != null) {
                msg.setSender(String.format("%s <%s@%s>", sender.getDisplayName(), sender.getName(), sender.getDomain()));
            }

            originIdToLocalId.put(originId, msg.getId());

            var localAddresses = msg.getDestination().stream().filter(this::isLocalAddress).collect(Collectors.toSet());
            var remoteAddresses = msg.getDestination().stream().filter(Predicate.not(this::isLocalAddress)).collect(Collectors.toSet());

            if (!localAddresses.isEmpty()) {
                // Do NOT filter the destination when sending to Zoho, to preserve full context for local users
                String zohoId = sendMessage(msg);
                if (zohoId != null) {
                    localIdToZohoId.put(msg.getId(), zohoId);
                }
            }

            if (!remoteAddresses.isEmpty()) {
                var remoteTargets = remoteAddresses.stream().collect(
                        Collectors.groupingBy(addr -> addr.split("@", 2)[1], Collectors.toSet()));

                for (var e : remoteTargets.entrySet()) {
                    var domain = e.getKey();
                    jobs.submit(domain, () -> {
                        reTry(() -> Clients.AdminMessagesClient.get(domain).remotePostMessage(msg), REMOTE_COMM_DEADLINE);
                    });
                }
            }

            return Result.ok(msg.getId());
        } catch (Exception e) {
            Log.severe("Post error: " + e.getMessage());
            e.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    public String sendMessage(Message message) throws Exception {
        if (message == null) throw new IllegalArgumentException("message cannot be null");
        var account = getAccount();
        if (account == null) throw new IllegalStateException("Zoho account not available");

        String url = MAIL_API_BASE + ACCOUNTS + "/" + account.accountId() + MESSAGES;
        // Target the single Zoho account's mailboxAddress
        var zohoMsg = ZohoMessageMapper.toZohoPayload(message, account.mailboxAddress());

        OAuthRequest request = new OAuthRequest(Verb.POST, url);
        request.addHeader("Accept", "application/json");
        request.addHeader("Content-Type", "application/json");
        String token = tokenManager.getValidAccessToken();
        request.addHeader("Authorization", "Zoho-oauthtoken " + token);
        request.setPayload(JSON.encode(zohoMsg)); // Send single object, not a list

        try (Response response = service.execute(request)) {
            if (response.isSuccessful()) {
                String body = response.getBody();
                Log.info("[ZOHO-API] sendMessage response body: " + body +"\n");
                
                // Decode the single object reply
                var reply = JSON.decode(body, ZohoSingleMessageReply.class);
                ZohoMessageMapper.toMessage(reply.data()); // Populate ID mappings
                Log.info("[ZOHO-API] Message posted. Zoho ID: " + (reply != null && reply.data() != null ? reply.data().messageId() : "null") +"\n");  
                return (reply != null && reply.data() != null) ? reply.data().messageId() : "OK";
            } else {
                Log.severe("[ZOHO-ERROR] sendMessage failed: " + response.getCode() + " / " + response.getBody() +"\n");
                return null;
            }
        }
    }

    @Override
    public Result<Message> getInboxMessage(String name, String mid, String pwd) {
        Log.info(() -> "getInboxMessage : name = %s, mid = %s\n".formatted(name, mid));

        if (badParams(name, mid, pwd))
            return Result.error(ErrorCode.BAD_REQUEST);

        return getUser(name, pwd).then(() -> {
            try {
                String zohoId = localIdToZohoId.get(mid);
                if (zohoId == null)
                    zohoId = mid;

                Message msg = getMessage(zohoId);
                if (msg != null) {
                    // Preserve the ID used for retrieval
                    msg.setId(mid);
                    return Result.ok(msg);
                } else {
                    return Result.error(Result.ErrorCode.NOT_FOUND);
                }
            } catch (Exception e) {
                Log.severe("Get inbox error: " + e.getMessage());
                e.printStackTrace();
                return Result.error(Result.ErrorCode.INTERNAL_ERROR);
            }
        });
    }


    private Message getMessage(String zohoMessageId) throws Exception {
        if (zohoMessageId == null) return null;
        var account = getAccount();
        if (account == null) throw new IllegalStateException("Zoho account not available");
    
        String folderId = zohoIdToFolderId(zohoMessageId);

        if (folderId == null) {
            Log.severe("[ZOHO-ERROR] Folder ID not found for Zoho message ID: " + zohoMessageId + ". Falling back to manual Inbox lookup.");
            folderId = getFolderId("Inbox");
        }
        
        if (folderId == null) {
            throw new IllegalStateException("Zoho Inbox folder not found");
        }

        // Use /content endpoint to get the body
        var url = MAIL_API_BASE + ACCOUNTS + "/" + account.accountId() + FOLDERS + "/" + folderId + MESSAGES + "/" + zohoMessageId + "/content";

        OAuthRequest request = new OAuthRequest(Verb.GET, url);
        String token = tokenManager.getValidAccessToken();
        request.addHeader("Authorization", "Zoho-oauthtoken " + token);

        try (Response response = service.execute(request)) {
            Log.info("[ZOHO-API] Fetching message content from: " + url + " response: " + response.getCode() +"\n");
            if (response.isSuccessful()) {
                var body = response.getBody();
                return ZohoMessageMapper.parseSingleMessage(body);
            } else {
                Log.severe("[ZOHO-ERROR] Failed to fetch message content from: " + url + " response: " + response.getCode() + " / " + response.getBody());
                if (response.getCode() >= 400 && response.getCode() < 500)
                    return null;
                throw new IllegalStateException("Zoho getMessage failed: " + response.getCode() + " / " + response.getBody());
            }
        }
    }

    private String getFolderId(String folderName) throws Exception {
        Log.info("[ZOHO-API] Retrieving folder ID for folder name: " + folderName +"\n");
        ZohoAccount account = getAccount();
        if (account == null) throw new IllegalStateException("Zoho account not available");
        
        // Clean slash assembly: /api/accounts/{id}/folders
        String url = MAIL_API_BASE + ACCOUNTS + "/" + account.accountId() + FOLDERS;
        
        OAuthRequest request = new OAuthRequest(Verb.GET, url);
        String token = tokenManager.getValidAccessToken();
        request.addHeader("Accept", "application/json");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("Authorization", "Zoho-oauthtoken " + token);

        try (Response response = service.execute(request)) {
            if (response.isSuccessful()) {
                String body = response.getBody();
                List<ZohoFolder> folders = JSON.decode(body, ZohoFolderReply.class).data();
                for (ZohoFolder folder : folders) {
                    if (folder.folderName().equalsIgnoreCase(folderName)) {
                        return folder.folderId();
                    }
                }
                return null;
            } else {
                throw new IllegalStateException("Zoho getFolderId failed: " + response.getCode() + " body " + response.getBody());
            }
        }
    }

    @Override
    public Result<List<String>> getAllInboxMessages(String name, String pwd) {
        Log.info("[ZOHO-GET-ALL] Fetching all inbox messages for user: " + name +"\n");
        try {
            List<Message> msgs = listMessages();
            
            List<String> mids = msgs.stream()
                .map(Message::getId)
                .collect(Collectors.toList());
            
            return Result.ok(mids);
        } catch (Exception e) {
            Log.severe("Get all error: " + e.getMessage());
            e.printStackTrace();
        }
        return Result.error(Result.ErrorCode.INTERNAL_ERROR);
    }

    private List<Message> listMessages() throws Exception {
        Log.info("[ZOHO-API] Listing messages with limit: " + MESSAGE_LIMIT +"\n");
        ZohoAccount account = getAccount();
        if (account == null) throw new IllegalStateException("Zoho account not available");

        String q ="?limit=" + MESSAGE_LIMIT;
        
        // Clean slash assembly: /api/accounts/{id}/messages/view
        String url = MAIL_API_BASE + ACCOUNTS + "/" + account.accountId() + MESSAGES + "/view" + q;

        OAuthRequest request = new OAuthRequest(Verb.GET, url);
        String token = tokenManager.getValidAccessToken();
        request.addHeader("Accept", "application/json");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("Authorization", "Zoho-oauthtoken " + token);

        try (Response response = service.execute(request)) {
            Log.info("[ZOHO-API] Fetching messages from: " + url +"\n");
            if (response.isSuccessful()) {
                String body = response.getBody();
                Log.info("[ZOHO-API] listMessages response body: " + body +"\n");
                List<ZohoMessage> zohoMsgs = JSON.decode(body, ZohoMessageReply.class).data();
                Log.info("[ZOHO-API] Retrieved " + (zohoMsgs != null ? zohoMsgs.size() : 0) + " messages from Zoho.\n");
                if (zohoMsgs == null) 
                    return Collections.emptyList();
                
                List<Message> msgs = new LinkedList<>();
                for (ZohoMessage zm : zohoMsgs) {
                    Message m = ZohoMessageMapper.toMessage(zm);
                    if (m != null) {
                        msgs.add(m);
                    }
                }
                return msgs;
            } else {
                Log.severe("[ZOHO-ERROR] listMessages failed: " + response.getCode() + " / " + response.getBody() +"\n");
                throw new IllegalStateException("Zoho listMessages failed: " + response.getCode());
            }
        }
    }

    @Override
    public Result<Void> removeInboxMessage(String name, String mid, String pwd) {
        try {
            String zohoId = localIdToZohoId.get(mid);
            if (zohoId == null) zohoId = mid;
            deleteMessage(zohoId);
            return Result.ok();
        } catch (Exception e) {
            Log.severe("Remove error: " + e.getMessage());
            e.printStackTrace();
        }
        return Result.error(Result.ErrorCode.INTERNAL_ERROR);
    }

    @Override
    public Result<Void> deleteMessage(String name, String mid, String pwd) {
        try {
            String zohoId = localIdToZohoId.get(mid);
            if (zohoId == null) zohoId = mid;

            Message msg = getMessage(zohoId);
            if (msg == null) return Result.error(Result.ErrorCode.NOT_FOUND);
            
            List<String> remoteAddresses = getRemoteRecipientAddresses(msg);
            for (String dest : remoteAddresses) {
                String domain = dest.split("@", 2)[1];
                jobs.submit(domain, () -> {
                    reTry(() -> Clients.AdminMessagesClient.get(domain).remoteDeleteMessage(msg.getId()), REMOTE_COMM_DEADLINE);
                });
            }
            deleteMessage(zohoId);
            return Result.ok();
        } catch (Exception e) {
            Log.severe("Delete error: " + e.getMessage());
            e.printStackTrace();
        }
        return Result.error(Result.ErrorCode.INTERNAL_ERROR);
    }

    protected boolean isLocalAddress(String address) {
        return address.endsWith(AT_THIS_DOMAIN);
    }

    private List<String> getRemoteRecipientAddresses(Message msg) {
        return msg.getDestination().stream().filter(Predicate.not(this::isLocalAddress)).collect(Collectors.toList());          
    } 
        
    private void deleteMessage(String zohoId) throws Exception {
        Log.info("[ZOHO-DELETE] Attempting to delete message with Zoho ID: " + zohoId +"\n");
        if (zohoId == null) return;
        var account = getAccount();
        if (account == null) throw new IllegalStateException("Zoho account not available");

        String folderId = zohoIdToFolderId(zohoId);
        if (folderId == null){ 
            Log.severe("[ZOHO-ERROR] Folder ID not found for Zoho message ID: " + zohoId + ". Falling back to manual Inbox lookup.");
            folderId = getFolderId("Inbox");
        }
        
        if (folderId == null) {
            throw new IllegalStateException("Zoho Inbox folder not found");
        }

        // Clean slash assembly: /api/accounts/{id}/folders/{id}/messages/{mid}
        var url = MAIL_API_BASE + ACCOUNTS + "/" + account.accountId() + FOLDERS + "/" + folderId + MESSAGES + "/" + zohoId + "?expunge=true";

        OAuthRequest request = new OAuthRequest(Verb.DELETE, url);
        String token = tokenManager.getValidAccessToken();
        request.addHeader("Accept", "application/json");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("Authorization", "Zoho-oauthtoken " + token);

        try (Response response = service.execute(request)) {
            if (response.isSuccessful() || response.getCode() == 204) return;
            throw new IllegalStateException("Zoho deleteMessage failed: " + response.getCode());
        }
    }

    @Override
    public Result<List<String>> searchInbox(String name, String pwd, String query) {
        try {
            List<Message> msgs = (query == null || query.strip().isEmpty()) ? listMessages() : listMessages(query);
            
            String upperQuery = query != null ? query.toUpperCase() : "";

            List<String> mids = msgs.stream()
                .filter(m -> upperQuery.isEmpty() || 
                             (m.getSubject() != null && m.getSubject().toUpperCase().contains(upperQuery)) || 
                             (m.getContents() != null && m.getContents().toUpperCase().contains(upperQuery)))
                .map(Message::getId)
                .collect(Collectors.toList());
            
            return Result.ok(mids);
        } catch (Exception e) {
            Log.severe("Search error: " + e.getMessage());
            e.printStackTrace();
        }
        return Result.error(Result.ErrorCode.INTERNAL_ERROR);
    }

    private List<Message> listMessages(String query) throws Exception {
        ZohoAccount account = getAccount();
        if (account == null) throw new IllegalStateException("Zoho account not available");
        
        String q = "?limit=" + MESSAGE_LIMIT + "&searchKey=entire:" + query;
        
        // Clean slash assembly: /api/accounts/{id}/messages/search
        String url = MAIL_API_BASE + ACCOUNTS + "/" + account.accountId() + MESSAGES + "/search" + q;
        Log.info("[ZOHO-API] Executing text search against URL: " + url +"\n");

        OAuthRequest request = new OAuthRequest(Verb.GET, url);
        String token = tokenManager.getValidAccessToken();
        request.addHeader("Accept", "application/json");
        request.addHeader("Content-Type", "application/json");
        request.addHeader("Authorization", "Zoho-oauthtoken " + token);

        try (Response response = service.execute(request)) {
            if (response.isSuccessful()) {
                String body = response.getBody();
                List<ZohoMessage> zohoMsgs = JSON.decode(body, ZohoMessageReply.class).data();
                if (zohoMsgs == null) return Collections.emptyList();
                
                List<Message> msgs = new ArrayList<>();
                for (ZohoMessage zm : zohoMsgs) {
                    Message m = ZohoMessageMapper.toMessage(zm);
                    if (m != null) {
                        msgs.add(m);
                    }
                }
                return msgs;
            } else {
                throw new IllegalStateException("Zoho listMessages failed: " + response.getCode());
            }
        }
    }   

    @Override
    public Result<Void> remotePostMessage(Message msg) {
        Log.info("[ZOHO-REMOTE-POST] Receiving remote post: " + msg +"\n");
        return doPostMessage(null, msg).mapToVoid();
    }

    @Override
    public Result<Void> remoteDeleteMessage(String mid) {
        Log.info("[ZOHO-REMOTE-DELETE] Receiving remote delete for mid: " + mid +"\n");
        try {
            String zohoId = localIdToZohoId.get(mid);
            if (zohoId == null) zohoId = mid;
            deleteMessage(zohoId);
            return Result.ok();
        } catch (Exception e) {
            Log.severe("Remote delete error: " + e.getMessage());
            e.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    @Override
    public Result<Void> remoteDeleteUserInbox(String name) {
        Log.info("[ZOHO-REMOTE-DELETE-INBOX] Receiving remote delete inbox for user: " + name +"\n");
        return Result.ok();
    }
}
