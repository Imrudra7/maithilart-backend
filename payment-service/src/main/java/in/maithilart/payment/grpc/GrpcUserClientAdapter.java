package in.maithilart.payment.grpc;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.grpc.config.MaithilGrpcChannelFactory;
import in.maithilart.common.grpc.user.UserGrpcServiceGrpc;
import in.maithilart.common.grpc.user.UserProfileIdRequest;
import in.maithilart.common.grpc.user.UserProfileProto;
import in.maithilart.payment.client.UserClient;
import in.maithilart.payment.client.dto.UserProfileResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class GrpcUserClientAdapter implements UserClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcUserClientAdapter.class);

    private final UserClient feignDelegate;
    private final MaithilGrpcChannelFactory channelFactory;

    public GrpcUserClientAdapter(
            @Qualifier("in.maithilart.payment.client.UserClient") UserClient feignDelegate,
            MaithilGrpcChannelFactory channelFactory) {
        this.feignDelegate = feignDelegate;
        this.channelFactory = channelFactory;
    }

    @Override
    public MaithilResponse<UserProfileResponse> getUserProfile(UUID id) {
        if (!channelFactory.isEnabled()) {
            return feignDelegate.getUserProfile(id);
        }
        try {
            var channel = channelFactory.getChannel("user", "localhost:9084");
            var stub = UserGrpcServiceGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(channelFactory.getDeadlineMs(), TimeUnit.MILLISECONDS);
            UserProfileProto proto = stub.getUserProfile(
                    UserProfileIdRequest.newBuilder().setUserId(id.toString()).build());
            UserProfileResponse dto = new UserProfileResponse();
            if (!proto.getId().isBlank()) dto.setId(UUID.fromString(proto.getId()));
            dto.setEmail(proto.getEmail());
            dto.setFullName(proto.getFullName());
            dto.setPhoneNumber(proto.getPhoneNumber());
            return MaithilResponse.success("USER_FETCHED", "User fetched via gRPC", dto);
        } catch (Exception ex) {
            log.warn("gRPC user.getUserProfile failed, falling back to Feign: {}", ex.getMessage());
            return feignDelegate.getUserProfile(id);
        }
    }
}
