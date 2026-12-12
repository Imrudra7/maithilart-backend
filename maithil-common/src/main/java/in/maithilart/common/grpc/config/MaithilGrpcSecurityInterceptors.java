package in.maithilart.common.grpc.config;

import io.grpc.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.UUID;

public final class MaithilGrpcSecurityInterceptors {

    private static final Logger log = LoggerFactory.getLogger(MaithilGrpcSecurityInterceptors.class);

    public static final Metadata.Key<String> INTERNAL_SECRET_KEY =
            Metadata.Key.of("x-internal-secret", Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> TRACE_ID_KEY =
            Metadata.Key.of("x-trace-id", Metadata.ASCII_STRING_MARSHALLER);

    private MaithilGrpcSecurityInterceptors() {}

    public static ServerInterceptor serverInterceptor(String expectedInternalSecret) {
        return new ServerInterceptor() {
            @Override
            public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                    ServerCall<ReqT, RespT> call,
                    Metadata headers,
                    ServerCallHandler<ReqT, RespT> next) {

                String incomingSecret = headers.get(INTERNAL_SECRET_KEY);
                if (expectedInternalSecret != null && !expectedInternalSecret.isBlank()
                        && !expectedInternalSecret.equals(incomingSecret)) {
                    log.warn("Rejected gRPC call {} due to invalid X-Internal-Secret",
                            call.getMethodDescriptor().getFullMethodName());
                    call.close(Status.PERMISSION_DENIED.withDescription("Invalid internal secret"), new Metadata());
                    return new ServerCall.Listener<>() {};
                }

                String traceId = headers.get(TRACE_ID_KEY);
                if (traceId == null || traceId.isBlank()) {
                    traceId = UUID.randomUUID().toString();
                }
                final String resolvedTraceId = traceId;
                MDC.put("traceId", resolvedTraceId);

                ServerCall.Listener<ReqT> delegate = next.startCall(call, headers);
                return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(delegate) {
                    @Override
                    public void onMessage(ReqT message) {
                        MDC.put("traceId", resolvedTraceId);
                        try {
                            super.onMessage(message);
                        } finally {
                            MDC.remove("traceId");
                        }
                    }

                    @Override
                    public void onHalfClose() {
                        MDC.put("traceId", resolvedTraceId);
                        try {
                            super.onHalfClose();
                        } finally {
                            MDC.remove("traceId");
                        }
                    }

                    @Override
                    public void onComplete() {
                        MDC.remove("traceId");
                        super.onComplete();
                    }

                    @Override
                    public void onCancel() {
                        MDC.remove("traceId");
                        super.onCancel();
                    }
                };
            }
        };
    }

    public static ClientInterceptor clientInterceptor(String internalSecret) {
        return new ClientInterceptor() {
            @Override
            public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(
                    MethodDescriptor<ReqT, RespT> method,
                    CallOptions callOptions,
                    Channel next) {
                return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, callOptions)) {
                    @Override
                    public void start(Listener<RespT> responseListener, Metadata headers) {
                        if (internalSecret != null && !internalSecret.isBlank()) {
                            headers.put(INTERNAL_SECRET_KEY, internalSecret);
                        }
                        String traceId = MDC.get("traceId");
                        if (traceId != null && !traceId.isBlank()) {
                            headers.put(TRACE_ID_KEY, traceId);
                        }
                        super.start(responseListener, headers);
                    }
                };
            }
        };
    }
}
