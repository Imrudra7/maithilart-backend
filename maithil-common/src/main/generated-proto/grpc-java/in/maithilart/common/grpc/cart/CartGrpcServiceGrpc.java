package in.maithilart.common.grpc.cart;

import static io.grpc.MethodDescriptor.generateFullMethodName;

/**
 */
@javax.annotation.Generated(
    value = "by gRPC proto compiler (version 1.68.1)",
    comments = "Source: cart.proto")
@io.grpc.stub.annotations.GrpcGenerated
public final class CartGrpcServiceGrpc {

  private CartGrpcServiceGrpc() {}

  public static final java.lang.String SERVICE_NAME = "in.maithilart.grpc.cart.CartGrpcService";

  // Static method descriptors that strictly reflect the proto.
  private static volatile io.grpc.MethodDescriptor<in.maithilart.common.grpc.cart.CartUserRequest,
      in.maithilart.common.grpc.cart.CartProto> getCheckoutCartMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "CheckoutCart",
      requestType = in.maithilart.common.grpc.cart.CartUserRequest.class,
      responseType = in.maithilart.common.grpc.cart.CartProto.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<in.maithilart.common.grpc.cart.CartUserRequest,
      in.maithilart.common.grpc.cart.CartProto> getCheckoutCartMethod() {
    io.grpc.MethodDescriptor<in.maithilart.common.grpc.cart.CartUserRequest, in.maithilart.common.grpc.cart.CartProto> getCheckoutCartMethod;
    if ((getCheckoutCartMethod = CartGrpcServiceGrpc.getCheckoutCartMethod) == null) {
      synchronized (CartGrpcServiceGrpc.class) {
        if ((getCheckoutCartMethod = CartGrpcServiceGrpc.getCheckoutCartMethod) == null) {
          CartGrpcServiceGrpc.getCheckoutCartMethod = getCheckoutCartMethod =
              io.grpc.MethodDescriptor.<in.maithilart.common.grpc.cart.CartUserRequest, in.maithilart.common.grpc.cart.CartProto>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "CheckoutCart"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.cart.CartUserRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.cart.CartProto.getDefaultInstance()))
              .setSchemaDescriptor(new CartGrpcServiceMethodDescriptorSupplier("CheckoutCart"))
              .build();
        }
      }
    }
    return getCheckoutCartMethod;
  }

  private static volatile io.grpc.MethodDescriptor<in.maithilart.common.grpc.cart.CartUserRequest,
      in.maithilart.common.grpc.cart.CartProto> getClearCartMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "ClearCart",
      requestType = in.maithilart.common.grpc.cart.CartUserRequest.class,
      responseType = in.maithilart.common.grpc.cart.CartProto.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<in.maithilart.common.grpc.cart.CartUserRequest,
      in.maithilart.common.grpc.cart.CartProto> getClearCartMethod() {
    io.grpc.MethodDescriptor<in.maithilart.common.grpc.cart.CartUserRequest, in.maithilart.common.grpc.cart.CartProto> getClearCartMethod;
    if ((getClearCartMethod = CartGrpcServiceGrpc.getClearCartMethod) == null) {
      synchronized (CartGrpcServiceGrpc.class) {
        if ((getClearCartMethod = CartGrpcServiceGrpc.getClearCartMethod) == null) {
          CartGrpcServiceGrpc.getClearCartMethod = getClearCartMethod =
              io.grpc.MethodDescriptor.<in.maithilart.common.grpc.cart.CartUserRequest, in.maithilart.common.grpc.cart.CartProto>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "ClearCart"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.cart.CartUserRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.cart.CartProto.getDefaultInstance()))
              .setSchemaDescriptor(new CartGrpcServiceMethodDescriptorSupplier("ClearCart"))
              .build();
        }
      }
    }
    return getClearCartMethod;
  }

  /**
   * Creates a new async stub that supports all call types for the service
   */
  public static CartGrpcServiceStub newStub(io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<CartGrpcServiceStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<CartGrpcServiceStub>() {
        @java.lang.Override
        public CartGrpcServiceStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new CartGrpcServiceStub(channel, callOptions);
        }
      };
    return CartGrpcServiceStub.newStub(factory, channel);
  }

  /**
   * Creates a new blocking-style stub that supports unary and streaming output calls on the service
   */
  public static CartGrpcServiceBlockingStub newBlockingStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<CartGrpcServiceBlockingStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<CartGrpcServiceBlockingStub>() {
        @java.lang.Override
        public CartGrpcServiceBlockingStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new CartGrpcServiceBlockingStub(channel, callOptions);
        }
      };
    return CartGrpcServiceBlockingStub.newStub(factory, channel);
  }

  /**
   * Creates a new ListenableFuture-style stub that supports unary calls on the service
   */
  public static CartGrpcServiceFutureStub newFutureStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<CartGrpcServiceFutureStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<CartGrpcServiceFutureStub>() {
        @java.lang.Override
        public CartGrpcServiceFutureStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new CartGrpcServiceFutureStub(channel, callOptions);
        }
      };
    return CartGrpcServiceFutureStub.newStub(factory, channel);
  }

  /**
   */
  public interface AsyncService {

    /**
     */
    default void checkoutCart(in.maithilart.common.grpc.cart.CartUserRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.cart.CartProto> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getCheckoutCartMethod(), responseObserver);
    }

    /**
     */
    default void clearCart(in.maithilart.common.grpc.cart.CartUserRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.cart.CartProto> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getClearCartMethod(), responseObserver);
    }
  }

  /**
   * Base class for the server implementation of the service CartGrpcService.
   */
  public static abstract class CartGrpcServiceImplBase
      implements io.grpc.BindableService, AsyncService {

    @java.lang.Override public final io.grpc.ServerServiceDefinition bindService() {
      return CartGrpcServiceGrpc.bindService(this);
    }
  }

  /**
   * A stub to allow clients to do asynchronous rpc calls to service CartGrpcService.
   */
  public static final class CartGrpcServiceStub
      extends io.grpc.stub.AbstractAsyncStub<CartGrpcServiceStub> {
    private CartGrpcServiceStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected CartGrpcServiceStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new CartGrpcServiceStub(channel, callOptions);
    }

    /**
     */
    public void checkoutCart(in.maithilart.common.grpc.cart.CartUserRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.cart.CartProto> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getCheckoutCartMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void clearCart(in.maithilart.common.grpc.cart.CartUserRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.cart.CartProto> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getClearCartMethod(), getCallOptions()), request, responseObserver);
    }
  }

  /**
   * A stub to allow clients to do synchronous rpc calls to service CartGrpcService.
   */
  public static final class CartGrpcServiceBlockingStub
      extends io.grpc.stub.AbstractBlockingStub<CartGrpcServiceBlockingStub> {
    private CartGrpcServiceBlockingStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected CartGrpcServiceBlockingStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new CartGrpcServiceBlockingStub(channel, callOptions);
    }

    /**
     */
    public in.maithilart.common.grpc.cart.CartProto checkoutCart(in.maithilart.common.grpc.cart.CartUserRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getCheckoutCartMethod(), getCallOptions(), request);
    }

    /**
     */
    public in.maithilart.common.grpc.cart.CartProto clearCart(in.maithilart.common.grpc.cart.CartUserRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getClearCartMethod(), getCallOptions(), request);
    }
  }

  /**
   * A stub to allow clients to do ListenableFuture-style rpc calls to service CartGrpcService.
   */
  public static final class CartGrpcServiceFutureStub
      extends io.grpc.stub.AbstractFutureStub<CartGrpcServiceFutureStub> {
    private CartGrpcServiceFutureStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected CartGrpcServiceFutureStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new CartGrpcServiceFutureStub(channel, callOptions);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<in.maithilart.common.grpc.cart.CartProto> checkoutCart(
        in.maithilart.common.grpc.cart.CartUserRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getCheckoutCartMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<in.maithilart.common.grpc.cart.CartProto> clearCart(
        in.maithilart.common.grpc.cart.CartUserRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getClearCartMethod(), getCallOptions()), request);
    }
  }

  private static final int METHODID_CHECKOUT_CART = 0;
  private static final int METHODID_CLEAR_CART = 1;

  private static final class MethodHandlers<Req, Resp> implements
      io.grpc.stub.ServerCalls.UnaryMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.ServerStreamingMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.ClientStreamingMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.BidiStreamingMethod<Req, Resp> {
    private final AsyncService serviceImpl;
    private final int methodId;

    MethodHandlers(AsyncService serviceImpl, int methodId) {
      this.serviceImpl = serviceImpl;
      this.methodId = methodId;
    }

    @java.lang.Override
    @java.lang.SuppressWarnings("unchecked")
    public void invoke(Req request, io.grpc.stub.StreamObserver<Resp> responseObserver) {
      switch (methodId) {
        case METHODID_CHECKOUT_CART:
          serviceImpl.checkoutCart((in.maithilart.common.grpc.cart.CartUserRequest) request,
              (io.grpc.stub.StreamObserver<in.maithilart.common.grpc.cart.CartProto>) responseObserver);
          break;
        case METHODID_CLEAR_CART:
          serviceImpl.clearCart((in.maithilart.common.grpc.cart.CartUserRequest) request,
              (io.grpc.stub.StreamObserver<in.maithilart.common.grpc.cart.CartProto>) responseObserver);
          break;
        default:
          throw new AssertionError();
      }
    }

    @java.lang.Override
    @java.lang.SuppressWarnings("unchecked")
    public io.grpc.stub.StreamObserver<Req> invoke(
        io.grpc.stub.StreamObserver<Resp> responseObserver) {
      switch (methodId) {
        default:
          throw new AssertionError();
      }
    }
  }

  public static final io.grpc.ServerServiceDefinition bindService(AsyncService service) {
    return io.grpc.ServerServiceDefinition.builder(getServiceDescriptor())
        .addMethod(
          getCheckoutCartMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              in.maithilart.common.grpc.cart.CartUserRequest,
              in.maithilart.common.grpc.cart.CartProto>(
                service, METHODID_CHECKOUT_CART)))
        .addMethod(
          getClearCartMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              in.maithilart.common.grpc.cart.CartUserRequest,
              in.maithilart.common.grpc.cart.CartProto>(
                service, METHODID_CLEAR_CART)))
        .build();
  }

  private static abstract class CartGrpcServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoFileDescriptorSupplier, io.grpc.protobuf.ProtoServiceDescriptorSupplier {
    CartGrpcServiceBaseDescriptorSupplier() {}

    @java.lang.Override
    public com.google.protobuf.Descriptors.FileDescriptor getFileDescriptor() {
      return in.maithilart.common.grpc.cart.CartProtoOuter.getDescriptor();
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.ServiceDescriptor getServiceDescriptor() {
      return getFileDescriptor().findServiceByName("CartGrpcService");
    }
  }

  private static final class CartGrpcServiceFileDescriptorSupplier
      extends CartGrpcServiceBaseDescriptorSupplier {
    CartGrpcServiceFileDescriptorSupplier() {}
  }

  private static final class CartGrpcServiceMethodDescriptorSupplier
      extends CartGrpcServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoMethodDescriptorSupplier {
    private final java.lang.String methodName;

    CartGrpcServiceMethodDescriptorSupplier(java.lang.String methodName) {
      this.methodName = methodName;
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.MethodDescriptor getMethodDescriptor() {
      return getServiceDescriptor().findMethodByName(methodName);
    }
  }

  private static volatile io.grpc.ServiceDescriptor serviceDescriptor;

  public static io.grpc.ServiceDescriptor getServiceDescriptor() {
    io.grpc.ServiceDescriptor result = serviceDescriptor;
    if (result == null) {
      synchronized (CartGrpcServiceGrpc.class) {
        result = serviceDescriptor;
        if (result == null) {
          serviceDescriptor = result = io.grpc.ServiceDescriptor.newBuilder(SERVICE_NAME)
              .setSchemaDescriptor(new CartGrpcServiceFileDescriptorSupplier())
              .addMethod(getCheckoutCartMethod())
              .addMethod(getClearCartMethod())
              .build();
        }
      }
    }
    return result;
  }
}
