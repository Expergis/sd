package sd2526.trab.impl.replication;

public class Operation {

    public enum Type {
        POST_MESSAGE,
        REMOVE_INBOX_MESSAGE,
        DELETE_MESSAGE,
        REMOTE_POST_MESSAGE,
        REMOTE_DELETE_MESSAGE,
        REMOTE_DELETE_USER_INBOX
    }

    private Type type;
    private String payload;
    private String originReplica;

    public Operation() {
    }

    public Operation(Type type, String payload, String originReplica) {
        this.type = type;
        this.payload = payload;
        this.originReplica = originReplica;
    }

    public Type getType() {
        return type;
    }

    public String getPayload() {
        return payload;
    }

    public String getOriginReplica() {
        return originReplica;
    }
}