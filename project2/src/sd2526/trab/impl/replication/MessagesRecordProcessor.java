package sd2526.trab.impl.replication;

import org.apache.kafka.clients.consumer.ConsumerRecord;

import sd2526.trab.api.java.Result;
import sd2526.trab.impl.java.servers.JavaMessages;
import sd2526.trab.impl.replication.MessageOperationPayloads.DeleteMessage;
import sd2526.trab.impl.replication.MessageOperationPayloads.PostMessage;
import sd2526.trab.impl.replication.MessageOperationPayloads.RemoteDeleteMessage;
import sd2526.trab.impl.replication.MessageOperationPayloads.RemoteDeleteUserInbox;
import sd2526.trab.impl.replication.MessageOperationPayloads.RemotePostMessage;
import sd2526.trab.impl.replication.MessageOperationPayloads.RemoveInboxMessage;
import sd2526.trab.impl.utils.JSON;

public class MessagesRecordProcessor implements RecordProcessor {

    private final JavaMessages messages;
    private final String localReplicaId;
    private final SyncPoint sync;

    public MessagesRecordProcessor(JavaMessages messages, String localReplicaId) {
        this.messages = messages;
        this.localReplicaId = localReplicaId;
        this.sync = SyncPoint.getSyncPoint();
    }

    @Override
    public void onReceive(ConsumerRecord<String, String> r) {
        Operation op = JSON.decode(r.value(), Operation.class);

        Result<?> res;

        switch (op.getType()) {
            case POST_MESSAGE -> {
                var p = JSON.decode(op.getPayload(), PostMessage.class);
                res = messages.applyPostMessage(p.pwd(), p.msg(), isOrigin(op));
            }

            case REMOVE_INBOX_MESSAGE -> {
                var p = JSON.decode(op.getPayload(), RemoveInboxMessage.class);
                res = messages.applyRemoveInboxMessage(p.name(), p.mid(), p.pwd());
            }

            case DELETE_MESSAGE -> {
                var p = JSON.decode(op.getPayload(), DeleteMessage.class);
                res = messages.applyDeleteMessage(p.name(), p.mid(), p.pwd(), isOrigin(op));
            }

            case REMOTE_POST_MESSAGE -> {
                var p = JSON.decode(op.getPayload(), RemotePostMessage.class);
                res = messages.applyRemotePostMessage(p.msg());
            }

            case REMOTE_DELETE_MESSAGE -> {
                var p = JSON.decode(op.getPayload(), RemoteDeleteMessage.class);
                res = messages.applyRemoteDeleteMessage(p.mid());
            }

            case REMOTE_DELETE_USER_INBOX -> {
                var p = JSON.decode(op.getPayload(), RemoteDeleteUserInbox.class);
                res = messages.applyRemoteDeleteUserInbox(p.name());
            }

            default -> {
                res = Result.error(Result.ErrorCode.BAD_REQUEST);
            }
        }

        String reply = isOrigin(op) ? encodeResult(res) : null;
        sync.setResult(r.offset(), reply);
    }

    private boolean isOrigin(Operation op) {
        return localReplicaId.equals(op.getOriginReplica());
    }

    private String encodeResult(Result<?> res) {
        if (res.isOK())
            return JSON.encode(KafkaResult.ok(JSON.encode(res.value())));

        return JSON.encode(KafkaResult.error(res.error()));
    }
}