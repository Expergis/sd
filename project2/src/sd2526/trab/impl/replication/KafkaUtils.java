package sd2526.trab.impl.replication;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutionException;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.errors.TopicExistsException;

public class KafkaUtils {

	public static final String KAFKA_ADDR = "localhost:9092,kafka:9092";

	public static void createTopics(List<String> topics) {
		for(String topic: topics) {
			createTopic(topic);
		}
	}

	public static void createTopic(String topic) {
		createTopic(topic, 1, 1);
	}

	public static void createTopic(String topic, int numPartitions, int replicationFactor) {
		try (AdminClient client = create()) {

			List<NewTopic> list = new ArrayList<NewTopic>();
			list.add(new NewTopic(topic, numPartitions, (short) replicationFactor));
			
			CreateTopicsResult result = client.createTopics(list);
			
			result.all().get();
			System.err.printf("Topic %s was created successfully\n", topic);


		} catch (ExecutionException x) {
			if (x.getCause() instanceof TopicExistsException) {
				System.err.printf("Topic %s already exists\n", topic);
				return;
			}

			throw new RuntimeException("Failed to create Kafka topic: " + topic, x);

		} catch (Exception e) {
			throw new RuntimeException("Failed to create Kafka topic: " + topic, e);
		}
	}

	static private AdminClient create() {
		Properties props = new Properties();
		props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA_ADDR);
		props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, "5000");
		return AdminClient.create(props);
	}
	
}