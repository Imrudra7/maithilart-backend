package in.maithilart.common.grpc.order;

import static io.grpc.MethodDescriptor.generateFullMethodName;

/**
 */
@javax.annotation.Generated(
    value = "by gRPC proto compiler (version 1.68.1)",
    comments = "Source: order.proto")
@io.grpc.stub.annotations.GrpcGenerated
public final class OrderGrpcServiceGrpc {

  private OrderGrpcServiceGrpc() {}

  public static final java.lang.String SERVICE_NAME = "in.maithilart.grpc.order.OrderGrpcService";

  // Static method descriptors that strictly reflect the proto.
  private static volatile io.grpc.MethodDescriptor<in.maithilart.common.grpc.order.OrderIdRequest,
      in.maithilart.common.grpc.order.OrderProto> getGetOrderMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "GetOrder",
      requestType = in.maithilart.common.grpc.order.OrderIdRequest.class,
      responseType = in.maithilart.common.grpc.order.OrderProto.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<in.maithilart.common.grpc.order.OrderIdRequest,
      in.maithilart.common.grpc.order.OrderProto> getGetOrderMethod() {
    io.grpc.MethodDescriptor<in.maithilart.common.grpc.order.OrderIdRequest, in.maithilart.common.grpc.order.OrderProto> getGetOrderMethod;
    if ((getGetOrderMethod = OrderGrpcServiceGrpc.getGetOrderMethod) == null) {
      synchronized (OrderGrpcServiceGrpc.class) {
        if ((getGetOrderMethod = OrderGrpcServiceGrpc.getGetOrderMethod) == null) {
          OrderGrpcServiceGrpc.getGetOrderMethod = getGetOrderMethod =
              io.grpc.MethodDescriptor.<in.maithilart.common.grpc.order.OrderIdRequest, in.maithilart.common.grpc.order.OrderProto>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "GetOrder"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.order.OrderIdRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.order.OrderProto.getDefaultInstance()))
              .setSchemaDescriptor(new OrderGrpcServiceMethodDescriptorSupplier("GetOrder"))
              .build();
        }
      }
    }
    return getGetOrderMethod;
  }

  private static volatile io.grpc.MethodDescriptor<in.maithilart.common.grpc.order.UpdateOrderStatusRequest,
      in.maithilart.common.grpc.order.OrderProto> getUpdateOrderStatusMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "UpdateOrderStatus",
      requestType = in.maithilart.common.grpc.order.UpdateOrderStatusRequest.class,
      responseType = in.maithilart.common.grpc.order.OrderProto.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<in.maithilart.common.grpc.order.UpdateOrderStatusRequest,
      in.maithilart.common.grpc.order.OrderProto> getUpdateOrderStatusMethod() {
    io.grpc.MethodDescriptor<in.maithilart.common.grpc.order.UpdateOrderStatusRequest, in.maithilart.common.grpc.order.OrderProto> getUpdateOrderStatusMethod;
    if ((getUpdateOrderStatusMethod = OrderGrpcServiceGrpc.getUpdateOrderStatusMethod) == null) {
      synchronized (OrderGrpcServiceGrpc.class) {
        if ((getUpdateOrderStatusMethod = OrderGrpcServiceGrpc.getUpdateOrderStatusMethod) == null) {
          OrderGrpcServiceGrpc.getUpdateOrderStatusMethod = getUpdateOrderStatusMethod =
              io.grpc.MethodDescriptor.<in.maithilart.common.grpc.order.UpdateOrderStatusRequest, in.maithilart.common.grpc.order.OrderProto>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "UpdateOrderStatus"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.order.UpdateOrderStatusRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.order.OrderProto.getDefaultInstance()))
              .setSchemaDescriptor(new OrderGrpcServiceMethodDescriptorSupplier("UpdateOrderStatus"))
              .build();
        }
      }
    }
    return getUpdateOrderStatusMethod;
  }

  /**
   * Creates a new async stub that supports all call types for the service
   */
  public static OrderGrpcServiceStub newStub(io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<OrderGrpcServiceStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<OrderGrpcServiceStub>() {
        @java.lang.Override
        public OrderGrpcServiceStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new OrderGrpcServiceStub(channel, callOptions);
        }
      };
    return OrderGrpcServiceStub.newStub(factory, channel);
  }

  /**
   * Creates a new blocking-style stub that supports unary and streaming output calls on the service
   */
  public static OrderGrpcServiceBlockingStub newBlockingStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<OrderGrpcServiceBlockingStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<OrderGrpcServiceBlockingStub>() {
        @java.lang.Override
        public OrderGrpcServiceBlockingStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new OrderGrpcServiceBlockingStub(channel, callOptions);
        }
      };
    return OrderGrpcServiceBlockingStub.newStub(factory, channel);
  }

  /**
   * Creates a new ListenableFuture-style stub that supports unary calls on the service
   */
  public static OrderGrpcServiceFutureStub newFutureStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<OrderGrpcServiceFutureStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<OrderGrpcServiceFutureStub>() {
        @java.lang.Override
        public OrderGrpcServiceFutureStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new OrderGrpcServiceFutureStub(channel, callOptions);
        }
      };
    return OrderGrpcServiceFutureStub.newStub(factory, channel);
  }

  /**
   */
  public interface AsyncService {

    /**
     */
    default void getOrder(in.maithilart.common.grpc.order.OrderIdRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.order.OrderProto> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getGetOrderMethod(), responseObserver);
    }

    /**
     */
    default void updateOrderStatus(in.maithilart.common.grpc.order.UpdateOrderStatusRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.order.OrderProto> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getUpdateOrderStatusMethod(), responseObserver);
    }
  }

  /**
   * Base class for the server implementation of the service OrderGrpcService.
   */
  public static abstract class OrderGrpcServiceImplBase
      implements io.grpc.BindableService, AsyncService {

    @java.lang.Override public final io.grpc.ServerServiceDefinition bindService() {
      return OrderGrpcServiceGrpc.bindService(this);
    }
  }

  /**
   * A stub to allow clients to do asynchronous rpc calls to service OrderGrpcService.
   */
  public static final class OrderGrpcServiceStub
      extends io.grpc.stub.AbstractAsyncStub<OrderGrpcServiceStub> {
    private OrderGrpcServiceStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected OrderGrpcServiceStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new OrderGrpcServiceStub(channel, callOptions);
    }

    /**
     */
    public void getOrder(in.maithilart.common.grpc.order.OrderIdRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.order.OrderProto> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getGetOrderMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void updateOrderStatus(in.maithilart.common.grpc.order.UpdateOrderStatusRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.order.OrderProto> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getUpdateOrderStatusMethod(), getCallOptions()), request, responseObserver);
    }
  }

  /**
   * A stub to allow clients to do synchronous rpc calls to service OrderGrpcService.
   */
  public static final class OrderGrpcServiceBlockingStub
      extends io.grpc.stub.AbstractBlockingStub<OrderGrpcServiceBlockingStub> {
    private OrderGrpcServiceBlockingStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected OrderGrpcServiceBlockingStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new OrderGrpcServiceBlockingStub(channel, callOptions);
    }

    /**
     */
    public in.maithilart.common.grpc.order.OrderProto getOrder(in.maithilart.common.grpc.order.OrderIdRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getGetOrderMethod(), getCallOptions(), request);
    }

    /**
     */
    public in.maithilart.common.grpc.order.OrderProto updateOrderStatus(in.maithilart.common.grpc.order.UpdateOrderStatusRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getUpdateOrderStatusMethod(), getCallOptions(), request);
    }
  }

  /**
   * A stub to allow clients to do ListenableFuture-style rpc calls to service OrderGrpcService.
   */
  public static final class OrderGrpcServiceFutureStub
      extends io.grpc.stub.AbstractFutureStub<OrderGrpcServiceFutureStub> {
    private OrderGrpcServiceFutureStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected OrderGrpcServiceFutureStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new OrderGrpcServiceFutureStub(channel, callOptions);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<in.maithilart.common.grpc.order.OrderProto> getOrder(
        in.maithilart.common.grpc.order.OrderIdRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getGetOrderMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<in.maithilart.common.grpc.order.OrderProto> updateOrderStatus(
        in.maithilart.common.grpc.order.UpdateOrderStatusRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getUpdateOrderStatusMethod(), getCallOptions()), request);
    }
  }

  private static final int METHODID_GET_ORDER = 0;
  private static final int METHODID_UPDATE_ORDER_STATUS = 1;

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
        case METHODID_GET_ORDER:
          serviceImpl.getOrder((in.maithilart.common.grpc.order.OrderIdRequest) request,
              (io.grpc.stub.StreamObserver<in.maithilart.common.grpc.order.OrderProto>) responseObserver);
          break;
        case METHODID_UPDATE_ORDER_STATUS:
          serviceImpl.updateOrderStatus((in.maithilart.common.grpc.order.UpdateOrderStatusRequest) request,
              (io.grpc.stub.StreamObserver<in.maithilart.common.grpc.order.OrderProto>) responseObserver);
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
          getGetOrderMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              in.maithilart.common.grpc.order.OrderIdRequest,
              in.maithilart.common.grpc.order.OrderProto>(
                service, METHODID_GET_ORDER)))
        .addMethod(
          getUpdateOrderStatusMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              in.maithilart.common.grpc.order.UpdateOrderStatusRequest,
              in.maithilart.common.grpc.order.OrderProto>(
                service, METHODID_UPDATE_ORDER_STATUS)))
        .build();
  }

  private static abstract class OrderGrpcServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoFileDescriptorSupplier, io.grpc.protobuf.ProtoServiceDescriptorSupplier {
    OrderGrpcServiceBaseDescriptorSupplier() {}

    @java.lang.Override
    public com.google.protobuf.Descriptors.FileDescriptor getFileDescriptor() {
      return in.maithilart.common.grpc.order.OrderProtoOuter.getDescriptor();
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.ServiceDescriptor getServiceDescriptor() {
      return getFileDescriptor().findServiceByName("OrderGrpcService");
    }
  }

  private static final class OrderGrpcServiceFileDescriptorSupplier
      extends OrderGrpcServiceBaseDescriptorSupplier {
    OrderGrpcServiceFileDescriptorSupplier() {}
  }

  private static final class OrderGrpcServiceMethodDescriptorSupplier
      extends OrderGrpcServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoMethodDescriptorSupplier {
    private final java.lang.String methodName;

    OrderGrpcServiceMethodDescriptorSupplier(java.lang.String methodName) {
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
      synchronized (OrderGrpcServiceGrpc.class) {
        result = serviceDescriptor;
        if (result == null) {
          serviceDescriptor = result = io.grpc.ServiceDescriptor.newBuilder(SERVICE_NAME)
              .setSchemaDescriptor(new OrderGrpcServiceFileDescriptorSupplier())
              .addMethod(getGetOrderMethod())
              .addMethod(getUpdateOrderStatusMethod())
              .build();
        }
      }
    }
    return result;
  }
}
