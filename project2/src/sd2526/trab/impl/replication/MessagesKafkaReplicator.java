package sd2526.trab.impl.replication;

import java.util.List;
import java.util.UUID;

import sd2526.trab.impl.java.servers.JavaMessages;
import sd2526.trab.impl.utils.IP;
import sd2526.trab.impl.utils.JSON;

public class MessagesKafkaReplicator {

    private static MessagesKafkaReplicator instance;

    private final String replicaId;
    private final String topic;
    private final KafkaPublisher publisher;
    private final SyncPoint sync;

    private MessagesKafkaReplicator(JavaMessages messages) {
        this.replicaId = UUID.randomUUID().toString();
        this.topic = "messages-" + IP.domain().replace('.', '-');
        this.sync = SyncPoint.getSyncPoint();

        KafkaUtils.createTopic(topic, 1, 1);

        this.publisher = KafkaPublisher.createPublisher(KafkaUtils.KAFKA_ADDR);

        KafkaSubscriber subscriber =
                KafkaSubscriber.createSubscriber(KafkaUtils.KAFKA_ADDR, List.of(topic));

        subscriber.start(new MessagesRecordProcessor(messages, replicaId));
    }

    public static synchronized MessagesKafkaReplicator get(JavaMessages messages) {
        if (instance == null)
            instance = new MessagesKafkaReplicator(messages);

        return instance;
    }

    public long publish(Operation.Type type, Object payload) {
        Operation op = new Operation(type, JSON.encode(payload), replicaId);
        return publisher.publish(topic, JSON.encode(op));
    }

    public String waitForResult(long offset) {
        return sync.waitForResult(offset);
    }

    public void waitForVersion(long version) {
        sync.waitForVersion(version);
    }

    public long version() {
        return sync.version();
    }

    public String replicaId() {
        return replicaId;
    }
}