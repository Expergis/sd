package sd2526.trab.server.util;

import java.util.HashSet;

import sd2526.trab.api.Message;
import sd2526.trab.api.User;
import sd2526.trab.api.grpc.MessagesProtoBuf.GrpcMessage;
import sd2526.trab.api.grpc.UsersProtoBuf.GrpcUser;
import sd2526.trab.api.grpc.UsersProtoBuf.GrpcUser.Builder;

public class DataModelAdaptor {

    public static User GrpcUser_to_User(GrpcUser from) {
        return new User(
                from.getName().isEmpty() ? null : from.getName(),
                from.hasPwd() ? from.getPwd() : null,
                from.hasDisplayName() ? from.getDisplayName() : null,
                from.hasDomain() ? from.getDomain() : null);
    }

    public static GrpcUser User_to_GrpcUser(User from) {
        Builder b = GrpcUser.newBuilder();

        if (from.getName() != null) {
            b.setName(from.getName());
        }

        if (from.getPwd() != null) {
            b.setPwd(from.getPwd());
        }

        if (from.getDisplayName() != null) {
            b.setDisplayName(from.getDisplayName());
        }

        if (from.getDomain() != null) {
            b.setDomain(from.getDomain());
        }

        return b.build();
    }

    public static Message GrpcMessage_to_Message(GrpcMessage from) {
        Message msg = new Message(
                from.getId().isEmpty() ? null : from.getId(),
                from.getSender(),
                new HashSet<>(from.getDestinationList()),
                from.getSubject(),
                from.getContents());
        msg.setCreationTime(from.getCreationTime());
        return msg;
    }

    public static GrpcMessage Message_to_GrpcMessage(Message from) {
        return GrpcMessage.newBuilder()
                .setId(from.getId())
                .setSender(from.getSender())
                .addAllDestination(from.getDestination())
                .setCreationTime(from.getCreationTime())
                .setSubject(from.getSubject())
                .setContents(from.getContents())
                .build();
    }

}
