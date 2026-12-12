package sd2526.trab.impl.replication;

import sd2526.trab.api.java.Result;

public record KafkaResult (boolean ok, String error, String value) {

    public static KafkaResult ok(String value) {
        return new KafkaResult(true, null, value);
    }

    public static KafkaResult error(Result.ErrorCode error) {
        return new KafkaResult(false, error.name(), null);
    }

}