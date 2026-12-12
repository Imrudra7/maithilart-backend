package in.maithilart.user.grpc;

import in.maithilart.common.grpc.user.UserGrpcServiceGrpc;
import in.maithilart.common.grpc.user.UserProfileIdRequest;
import in.maithilart.common.grpc.user.UserProfileProto;
import in.maithilart.user.dto.UserProfileResponse;
import in.maithilart.user.service.IUserProfileService;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class UserGrpcServerImpl extends UserGrpcServiceGrpc.UserGrpcServiceImplBase {

    private final IUserProfileService profileService;

    public UserGrpcServerImpl(IUserProfileService profileService) {
        this.profileService = profileService;
    }

    @Override
    public void getUserProfile(UserProfileIdRequest request, StreamObserver<UserProfileProto> responseObserver) {
        try {
            UserProfileResponse profile = profileService.getUserById(UUID.fromString(request.getUserId()));
            UserProfileProto proto = UserProfileProto.newBuilder()
                    .setId(profile.getId() != null ? profile.getId().toString() : "")
                    .setEmail(profile.getEmail() != null ? profile.getEmail() : "")
                    .setFullName(profile.getFullName() != null ? profile.getFullName() : "")
                    .setPhoneNumber(profile.getPhoneNumber() != null ? profile.getPhoneNumber() : "")
                    .build();
            responseObserver.onNext(proto);
            responseObserver.onCompleted();
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }
}
