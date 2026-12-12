package sd2526.trab.server.java;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import sd2526.trab.api.Message;
import sd2526.trab.api.User;
import sd2526.trab.api.java.Messages;
import sd2526.trab.api.java.Result;
import sd2526.trab.api.java.Result.ErrorCode;
import sd2526.trab.api.java.Users;
import sd2526.trab.clients.java.ClientFactory;
import sd2526.trab.clients.java.MessagesClientFactory;
import sd2526.trab.clients.java.UsersClientFactory;
import sd2526.trab.server.persistence.Hibernate;

public class JavaMessages implements Messages {
    //Useful constants:
    private static final String UNKNOWN_USER =     "UNKNOWN USER";
    public static final String TIMEOUT =           "TIMEOUT";
    public static final int PROPAGATION_PERIOD =    90000;
    public static final int RESTING_PERIOD =        2000;

    private static final Logger log = Logger.getLogger(JavaMessages.class.getName());

    //single static instance of class
    private static JavaMessages instance;

    private final String localDomain;
    private final Hibernate hibernate;
    private final ClientFactory<Users> usersFactory;
    private final ClientFactory<Messages> messagesFactory;

    private Users localUsers;

    private JavaMessages(String localDomain) {
        this.hibernate = Hibernate.getInstance();
        this.usersFactory = new UsersClientFactory();
        this.messagesFactory = new MessagesClientFactory();
        this.localDomain = localDomain;
    }

    // Create a getter to fetch the instance
    synchronized public static JavaMessages getInstance(String localDomain) {
        if (instance == null)
            instance = new JavaMessages(localDomain);

        return instance;
    }

    @Override
    public Result<String> postMessage(String pwd, Message msg) {
        log.info(() -> "postMessage - msg=" + msg);

        if (msg == null || msg.getSender() == null || msg.getDestination() == null) {
            log.info("ERROR: msg object or parameters invalid");
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        boolean propagatedPost = ifSenderFormat(msg.getSender()); //has <...>
        String sender = parseName(msg.getSender());

        //check if message is in the origin domain, aka not propagating
        if (!propagatedPost) {
            log.info("Processing origin post in domain: " + localDomain);

            // does sender exist?
            var r = getLocalUser(sender, pwd);
            if (!r.isOK()) return Result.error(r);

            // Format sender as: "Display Name <user@domain>"
            User s = r.value();
            msg.setSender(String.format("%s <%s@%s>", s.getDisplayName(), s.getName(), s.getDomain()));

            // Ensure message has a unique ID
            if (msg.getId() == null) msg.setId(UUID.randomUUID().toString());
        }

        try {
            // Check for idempotency: if ID is provided, check if it already exists
            Result<Boolean> r = messageExists(msg.getId());
            if (r.isOK() && r.value()) {
                log.info("Message already exists. Idempotent return.");
                return Result.ok(msg.getId());
            }
        } catch (Exception e) {
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }

        if(!propagatedPost) { // origin handles bounces and propagation
            Set<String> validDestinations = new HashSet<>();
            Set<String> remoteDomains = new HashSet<>();

            for (String dest : msg.getDestination()) {
                String domain = parseDomain(dest);
                // Verify if recipient actually exists
                if (noDestinationUser(dest)) {
                    sendBounce(msg, dest, UNKNOWN_USER);
                    continue;
                }
                if (!domain.equals(localDomain)) {
                    remoteDomains.add(domain);
                }
                validDestinations.add(dest);
            }

            //only save the recipients that existed
            msg.setDestination(validDestinations);

            // propagate to each UNIQUE domain (no duplicate calls)
            remoteDomains.forEach(domain ->
                    propagatePostAsync(domain, msg));
        }

        try {
            // Persist locally if there are destinations for this msg
            if (!msg.getDestination().isEmpty()) {
                hibernate.persist(msg);
                log.info("Message " + msg.getId() + " successfully persisted in " + localDomain);
            }
        } catch (Exception e) {
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }

        return Result.ok(msg.getId());
    }

    /* postMessage helpers: */

    /**
     * Background task to retry message delivery to remote domain.
     * Retries every 5 seconds for up to 90 seconds.
     * @param domain domain name to deliver to
     * @param msg message to deliver
     */
    private void propagatePostAsync(String domain, Message msg) {
        new Thread(() -> {
            long limit = System.currentTimeMillis() + PROPAGATION_PERIOD;

            int attempt = 0;
            while (System.currentTimeMillis() < limit) {
                log.info("POST_RETRY: Attempt "+ attempt +" for " + msg.getId() + " to " + domain);

                try {
                    Messages client = messagesFactory.get(domain);
                    if (client.postMessage("", msg).isOK()){
                        log.info("POST: Successfully propagated to " + domain);
                        return;
                    }
                } catch (Exception e) {
                    log.info("Client threw an exception, will retry: " + e.getMessage());
                }

                attempt++;
                if (System.currentTimeMillis() + RESTING_PERIOD > limit) break;
                try { Thread.sleep(RESTING_PERIOD); } catch (Exception ignored) {}
            }

            //after 90 seconds, every destination in this domain fails
            for (String recipient : msg.getDestination()) {
                if (domain.equals(parseDomain(recipient))) {
                    log.info("POST_FAILURE: Could not propagate to " + domain +
                            " after 90 seconds. Sending bounce for " + recipient);
                    sendBounce(msg, recipient, TIMEOUT);
                }
            }
        }).start();
    }


    /**
     * Generates a "Bounce" message when a recipient is unknown or unreachable.
     * Persisted locally in the sender's domain.
     * @param orig message that failed to send
     * @param dest destination that is unknown or unreachable
     * @param reason reason for failure, could be "TIMEOUT" or "UNKNOWN USER"
     */
    private void sendBounce(Message orig, String dest, String reason) {
        log.info("["+reason +"]: Generating bounce message for "+dest);

        String bounceId = orig.getId() + "." + dest;

        String bounceRecipient = ifSenderFormat(orig.getSender()) ?
                orig.getSender().split("<")[1].replace(">", "")
                : orig.getSender();

        Message bounce = new Message(
                bounceId,
                orig.getSender(),
                bounceRecipient,
                String.format("FAILED TO SEND %s TO %s: %s", orig.getId(), dest, reason),
                orig.getContents()
        );

        try {
            hibernate.persist(bounce);
            log.info("Bounce persisted: " + bounceId);
        } catch (Exception e) {
            log.severe("Failed to persist bounce message for " +
                    dest + ": " + e.getMessage());
        }
    }

    /**
     * Checks if a destination user exists, either locally or in a remote domain
     * @param destination name of user to search for
     * @return true if the user definitely does not exist, false otherwise
     */
    private boolean noDestinationUser(String destination) {
        String domain = parseDomain(destination);
        String name = parseName(destination);

        //check if users is remote
        Users users;
        try {
            users = (domain.equals(localDomain)) ?
                    getLocalUsers() : usersFactory.get(domain);
        } catch (Exception e) {
            return false; //server no responding, dont bounce yet
        }

        if (users == null) return false;

        Result<Boolean> r = users.userExists(name);
        if(!r.isOK()) return r.error() == ErrorCode.NOT_FOUND;

        return !r.value(); //false if it was found
    }

    @Override
    public Result<Message> getInboxMessage(String name, String mid, String pwd) {
        log.info(() -> "INFO: getInboxMessage - name=" + name + " mid=" + mid);

        if (mid == null) {
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        var r = getLocalUser(name, pwd);
        if (!r.isOK()) return Result.error(r);
        User user = r.value();

        try {
            Message msg = hibernate.get(Message.class, mid);
            if (msg == null) {
                log.info("ERROR: Message does not exist");
                return Result.error(ErrorCode.NOT_FOUND);
            }

            String userId = parseName(name);
            String fullAddress = userId + "@" + user.getDomain();

            if (msg.getDestination().contains(userId) || msg.getDestination().contains(fullAddress))
                return Result.ok(msg);

            log.info("ERROR: Message not in user's inbox.");
            return Result.error(ErrorCode.NOT_FOUND);
        } catch (Exception e) {
            e.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    @Override
    public Result<List<String>> getAllInboxMessages(String name, String pwd) {
        return searchInbox(name, pwd, "");
    }

    @Override
    public Result<Void> removeInboxMessage(String name, String mid, String pwd) {
        log.info(() -> "INFO: removeInboxMessage - name=" + name + " mid=" + mid);

        if (mid == null) {
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        var r = getLocalUser(name, pwd);
        if (!r.isOK()) return Result.error(r);
        User user = r.value();

        try {
            Message msg = hibernate.get(Message.class, mid);
            if (msg == null) {
                return Result.error(ErrorCode.NOT_FOUND);
            }

            String userId = parseName(name);
            String fullAddress = userId + "@" + user.getDomain();

            // Only remove if it's actually in their inbox
            if (msg.getDestination().remove(userId) || msg.getDestination().remove(fullAddress)) {
                hibernate.update(msg);
                return Result.ok(null); // Corresponds to NO_CONTENT?????
            }

            return Result.error(ErrorCode.NOT_FOUND);
        } catch (Exception e) {
            e.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    @Override
    public Result<Void> deleteMessage(String name, String mid, String pwd) {
        log.info(() -> "INFO: deleteMessage - name=" + name + " mid=" + mid);

        if (mid == null) return Result.error(ErrorCode.BAD_REQUEST);

        try {
            Message msg = hibernate.get(Message.class, mid);

            // Asynchronous/idempotent deletion shouldn't throw error if not found
            if (msg == null) return Result.ok(null);

            // Check that user = sender
            if (!parseName(msg.getSender()).equals(parseName(name)))
                return Result.error(ErrorCode.FORBIDDEN);

            if (parseDomain(msg.getSender()).equals(localDomain)) { //in sender domain:
                var r = getLocalUser(name, pwd);
                if (!r.isOK()) return Result.error(r);

                long ageInMillis = System.currentTimeMillis() - msg.getCreationTime();
                if (ageInMillis > 30000) return Result.ok(null); // Too old to delete!

                log.info("Propagating delete to remote domains for message " + mid);
                msg.getDestination().stream()
                        .map(this::parseDomain)
                        .filter(domain -> !domain.equals(localDomain))
                        .distinct() // remove duplicates
                        .forEach(domain -> propagateDeleteAsync(domain, name, mid));
            }

            hibernate.delete(msg); //wipe local record
            return Result.ok(null);
        } catch (Exception e) {
            e.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    /* deleteMessage helper: */

    /**
     * Background task to retry message deletion to remote domain
     * Retries every 5 seconds for up to 90 seconds
     *
     * @param domain The target domain where the message should be deleted.
     * @param user   The username of the sender who initiated the deletion.
     * @param mid    The unique identifier of the message to be removed.
     */
    private void propagateDeleteAsync(String domain, String user, String mid) {
        new Thread(() -> {
            long limit = System.currentTimeMillis() + PROPAGATION_PERIOD;
            int attempt = 0;
            while (System.currentTimeMillis() < limit) {
                log.info("DELETE_RETRY: Attempt "+ attempt +" for " + mid + " to " + domain);

                try {
                    Messages client = messagesFactory.get(domain);

                    Result<Boolean> msgExists = client.messageExists(mid);
                    boolean confirmMsg = msgExists.isOK() && msgExists.value();

                    //only try to delete if the message is confirmed to exist
                    if (confirmMsg && client.deleteMessage(user, mid, "").isOK()) {
                        log.info("DELETE: Successfully propagated to " + domain);
                        return; // Success! Exit thread.
                    }
                } catch (Exception e) {
                    log.info("Client threw an exception, will retry: " + e.getMessage());
                }

                attempt++;
                try { Thread.sleep(RESTING_PERIOD); } catch (Exception ignored) {}
            }
        }).start();
    }
    @Override
    public Result<List<String>> searchInbox(String name, String pwd, String query) {
        log.info(() -> "INFO: searchInbox - name=" + name + " query=" + query);

        if (query == null) {
            return Result.error(ErrorCode.BAD_REQUEST);
        }

        var r = getLocalUser(name, pwd);
        if (!r.isOK()) return Result.error(r);

        String userId = parseName(name);
        String fullAddress = userId + "@" + r.value().getDomain();
        String safeQuery = query.toLowerCase().replace("'", "''");

        // Search within user's destinations where subject or contents match the query
        String jpql = "SELECT m.id FROM Message m JOIN m.destination d WHERE (d = '" + userId + "' OR d = '" + fullAddress + "') "
                + "AND (lower(m.subject) LIKE '%" + safeQuery + "%' OR lower(m.contents) LIKE '%" + safeQuery + "%')";

        try {
            return Result.ok(hibernate.jpql(jpql, String.class));
        } catch (Exception e) {
            e.printStackTrace();
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    public Result<Boolean> messageExists(String mid) {
        try {
            Message msg = hibernate.get(Message.class, mid);
            return Result.ok(msg != null);
        } catch (Exception e) {
            return Result.error(ErrorCode.INTERNAL_ERROR);
        }
    }

    /* JavaMessages useful helpers: */

    /**
     * Detects if a sender string is in the correct propagated format.
     * @param name The sender string to evaluate
     * @return true if the string has <, > and @, (e.g., {@code "User <u@d>"})
     * false otherwise.
     */
    private boolean ifSenderFormat(String name) {
        return name.contains("<") && name.contains(">") && name.contains("@");
    }

    /**
     * Extracts the username from a variety of address formats.
     *
     * @param name The address string (e.g., {@code "User <u@d>"}, {@code "u@d"}, or {@code "u"}).
     * @return The isolated username, or the original string if no delimiters are found.
     */
    private String parseName(String name) {
        if (name == null) return null;

        // If it's a normalized sender: "Name <user@domain>"
        if (ifSenderFormat(name)) {
            name = name.substring(name.indexOf("<") + 1, name.indexOf(">"));
        }

        // Now it's just "user@domain" or "user"
        return name.contains("@") ? name.split("@")[0] : name;
    }

    /**
     * Extracts the domain name from a variety of address formats.
     *
     * @param address The address string (e.g., {@code "User <u@d>"}, {@code "u@d"}, or {@code "u"}).
     * @return The isolated domain name, or the {@code localDomain} if no delimiters are found.
     */
    private String parseDomain(String address) {
        if (address == null) return localDomain;

        // If it's a normalized sender: "Name <user@domain>"
        if (ifSenderFormat(address)) {
            address = address.substring(address.indexOf("<") + 1, address.indexOf(">"));
        }

        // Now it's just "user@domain" or "user"
        return address.contains("@") ? address.split("@")[1] : localDomain;
    }

    /**
     * Authenticates a local user using the Users service getUser.
     *
     * @param name - the name of the user
     * @param pwd - password of the user
     *
     * @return (OK, the user object, if the name exists and pwd matches the existing password)
     * FORBIDDEN if the password is incorrect or the user does not exist;
     * BAD_REQUEST if the parameters are invalid (e.g., null parameters).
     * SERVICE_UNAVAILABLE if after 30 seconds we fail to access the users server
     */
    private Result<User> getLocalUser(String name, String pwd) {
        try {
            // If getLocalUsers() fails discovery, it throws RuntimeException
            Result<User> r = getLocalUsers().getUser(name, pwd);

            if (r.isOK()) return r;

            // local Users failed to getUser
            log.info("ERROR: Authentication failed for sender.");
            return r;

        } catch (Exception e) {
            log.info("getLocalUser failed with error: " + e.getMessage());
            return Result.error(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    /**
     * Returns localUsers or, if its has not been initialized,
     * attempt to fetch local users client
     * @return Users (of local domain)
     * @throws RuntimeException Discovery fails for 30s
     */
    private Users getLocalUsers() throws RuntimeException{
        if (localUsers == null) {
            localUsers = usersFactory.get(localDomain);
        }
        return localUsers;
    }

}
