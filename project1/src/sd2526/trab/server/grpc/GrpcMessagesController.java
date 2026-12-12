package sd2526.trab.server.grpc;

import com.google.protobuf.Empty;

import io.grpc.BindableService;
import io.grpc.ServerServiceDefinition;
import io.grpc.stub.StreamObserver;
import sd2526.trab.api.grpc.GrpcMessagesGrpc;
import sd2526.trab.api.grpc.MessagesProtoBuf.DeleteMessageArgs;
import sd2526.trab.api.grpc.MessagesProtoBuf.GetAllInboxMessagesArgs;
import sd2526.trab.api.grpc.MessagesProtoBuf.GetAllInboxMessagesResult;
import sd2526.trab.api.grpc.MessagesProtoBuf.GetInboxMessageArgs;
import sd2526.trab.api.grpc.MessagesProtoBuf.GrpcMessage;
import sd2526.trab.api.grpc.MessagesProtoBuf.PostMessageArgs;
import sd2526.trab.api.grpc.MessagesProtoBuf.PostMessageResult;
import sd2526.trab.api.grpc.MessagesProtoBuf.RemoveInboxMessageArgs;
import sd2526.trab.api.grpc.MessagesProtoBuf.SearchInboxArgs;
import sd2526.trab.api.grpc.MessagesProtoBuf.SearchInboxResult;
import sd2526.trab.api.grpc.MessagesProtoBuf.MessageExistsArgs;
import sd2526.trab.api.grpc.MessagesProtoBuf.MessageExistsResult;
import sd2526.trab.api.java.Messages;
import sd2526.trab.server.java.JavaMessages;
import static sd2526.trab.server.util.DataModelAdaptor.GrpcMessage_to_Message;
import static sd2526.trab.server.util.DataModelAdaptor.Message_to_GrpcMessage;

public class GrpcMessagesController extends GrpcController implements GrpcMessagesGrpc.AsyncService, BindableService {

    final Messages impl;

    public GrpcMessagesController(String domain) {
        this.impl = JavaMessages.getInstance(domain);
    }

    @Override
    public final ServerServiceDefinition bindService() {
        return GrpcMessagesGrpc.bindService(this);
    }

    @Override
    public void postMessage(PostMessageArgs request, StreamObserver<PostMessageResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.postMessage(request.getPwd(), GrpcMessage_to_Message(request.getMessage())),
                (mid) -> PostMessageResult.newBuilder().setMid(mid).build());
    }

    @Override
    public void getInboxMessage(GetInboxMessageArgs request, StreamObserver<GrpcMessage> responseObserver) {
        super.toGrpcResult(responseObserver, impl.getInboxMessage(request.getName(), request.getMid(), request.getPwd()),
                (msg) -> Message_to_GrpcMessage(msg));
    }

    @Override
    public void getAllInboxMessages(GetAllInboxMessagesArgs request, StreamObserver<GetAllInboxMessagesResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.getAllInboxMessages(request.getName(), request.getPwd()),
                (mids) -> GetAllInboxMessagesResult.newBuilder().addAllMids(mids).build());
    }

    @Override
    public void removeInboxMessage(RemoveInboxMessageArgs request, StreamObserver<Empty> responseObserver) {
        super.toGrpcResult(responseObserver, impl.removeInboxMessage(request.getName(), request.getMid(), request.getPwd()),
                (v) -> Empty.getDefaultInstance());
    }

    @Override
    public void deleteMessage(DeleteMessageArgs request, StreamObserver<Empty> responseObserver) {
        super.toGrpcResult(responseObserver, impl.deleteMessage(request.getName(), request.getMid(), request.getPwd()),
                (v) -> Empty.getDefaultInstance());
    }

    @Override
    public void searchInbox(SearchInboxArgs request, StreamObserver<SearchInboxResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.searchInbox(request.getName(), request.getPwd(), request.getQuery()),
                (mids) -> SearchInboxResult.newBuilder().addAllMids(mids).build());
    }

    @Override
    public void messageExists(MessageExistsArgs request, StreamObserver<MessageExistsResult> responseObserver) {
        super.toGrpcResult(responseObserver, impl.messageExists(request.getMid()),
                (exists) -> MessageExistsResult.newBuilder().setExists(exists).build());
    }
}
