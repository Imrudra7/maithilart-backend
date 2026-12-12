package in.maithilart.common.grpc.inventory;

import static io.grpc.MethodDescriptor.generateFullMethodName;

/**
 */
@javax.annotation.Generated(
    value = "by gRPC proto compiler (version 1.68.1)",
    comments = "Source: inventory.proto")
@io.grpc.stub.annotations.GrpcGenerated
public final class InventoryGrpcServiceGrpc {

  private InventoryGrpcServiceGrpc() {}

  public static final java.lang.String SERVICE_NAME = "in.maithilart.grpc.inventory.InventoryGrpcService";

  // Static method descriptors that strictly reflect the proto.
  private static volatile io.grpc.MethodDescriptor<in.maithilart.common.grpc.inventory.BulkStockRequest,
      in.maithilart.common.grpc.inventory.BulkStockResponse> getGetBulkStocksMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "GetBulkStocks",
      requestType = in.maithilart.common.grpc.inventory.BulkStockRequest.class,
      responseType = in.maithilart.common.grpc.inventory.BulkStockResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<in.maithilart.common.grpc.inventory.BulkStockRequest,
      in.maithilart.common.grpc.inventory.BulkStockResponse> getGetBulkStocksMethod() {
    io.grpc.MethodDescriptor<in.maithilart.common.grpc.inventory.BulkStockRequest, in.maithilart.common.grpc.inventory.BulkStockResponse> getGetBulkStocksMethod;
    if ((getGetBulkStocksMethod = InventoryGrpcServiceGrpc.getGetBulkStocksMethod) == null) {
      synchronized (InventoryGrpcServiceGrpc.class) {
        if ((getGetBulkStocksMethod = InventoryGrpcServiceGrpc.getGetBulkStocksMethod) == null) {
          InventoryGrpcServiceGrpc.getGetBulkStocksMethod = getGetBulkStocksMethod =
              io.grpc.MethodDescriptor.<in.maithilart.common.grpc.inventory.BulkStockRequest, in.maithilart.common.grpc.inventory.BulkStockResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "GetBulkStocks"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.inventory.BulkStockRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  in.maithilart.common.grpc.inventory.BulkStockResponse.getDefaultInstance()))
              .setSchemaDescriptor(new InventoryGrpcServiceMethodDescriptorSupplier("GetBulkStocks"))
              .build();
        }
      }
    }
    return getGetBulkStocksMethod;
  }

  /**
   * Creates a new async stub that supports all call types for the service
   */
  public static InventoryGrpcServiceStub newStub(io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<InventoryGrpcServiceStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<InventoryGrpcServiceStub>() {
        @java.lang.Override
        public InventoryGrpcServiceStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new InventoryGrpcServiceStub(channel, callOptions);
        }
      };
    return InventoryGrpcServiceStub.newStub(factory, channel);
  }

  /**
   * Creates a new blocking-style stub that supports unary and streaming output calls on the service
   */
  public static InventoryGrpcServiceBlockingStub newBlockingStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<InventoryGrpcServiceBlockingStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<InventoryGrpcServiceBlockingStub>() {
        @java.lang.Override
        public InventoryGrpcServiceBlockingStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new InventoryGrpcServiceBlockingStub(channel, callOptions);
        }
      };
    return InventoryGrpcServiceBlockingStub.newStub(factory, channel);
  }

  /**
   * Creates a new ListenableFuture-style stub that supports unary calls on the service
   */
  public static InventoryGrpcServiceFutureStub newFutureStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<InventoryGrpcServiceFutureStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<InventoryGrpcServiceFutureStub>() {
        @java.lang.Override
        public InventoryGrpcServiceFutureStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new InventoryGrpcServiceFutureStub(channel, callOptions);
        }
      };
    return InventoryGrpcServiceFutureStub.newStub(factory, channel);
  }

  /**
   */
  public interface AsyncService {

    /**
     */
    default void getBulkStocks(in.maithilart.common.grpc.inventory.BulkStockRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.inventory.BulkStockResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getGetBulkStocksMethod(), responseObserver);
    }
  }

  /**
   * Base class for the server implementation of the service InventoryGrpcService.
   */
  public static abstract class InventoryGrpcServiceImplBase
      implements io.grpc.BindableService, AsyncService {

    @java.lang.Override public final io.grpc.ServerServiceDefinition bindService() {
      return InventoryGrpcServiceGrpc.bindService(this);
    }
  }

  /**
   * A stub to allow clients to do asynchronous rpc calls to service InventoryGrpcService.
   */
  public static final class InventoryGrpcServiceStub
      extends io.grpc.stub.AbstractAsyncStub<InventoryGrpcServiceStub> {
    private InventoryGrpcServiceStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected InventoryGrpcServiceStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new InventoryGrpcServiceStub(channel, callOptions);
    }

    /**
     */
    public void getBulkStocks(in.maithilart.common.grpc.inventory.BulkStockRequest request,
        io.grpc.stub.StreamObserver<in.maithilart.common.grpc.inventory.BulkStockResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getGetBulkStocksMethod(), getCallOptions()), request, responseObserver);
    }
  }

  /**
   * A stub to allow clients to do synchronous rpc calls to service InventoryGrpcService.
   */
  public static final class InventoryGrpcServiceBlockingStub
      extends io.grpc.stub.AbstractBlockingStub<InventoryGrpcServiceBlockingStub> {
    private InventoryGrpcServiceBlockingStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected InventoryGrpcServiceBlockingStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new InventoryGrpcServiceBlockingStub(channel, callOptions);
    }

    /**
     */
    public in.maithilart.common.grpc.inventory.BulkStockResponse getBulkStocks(in.maithilart.common.grpc.inventory.BulkStockRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getGetBulkStocksMethod(), getCallOptions(), request);
    }
  }

  /**
   * A stub to allow clients to do ListenableFuture-style rpc calls to service InventoryGrpcService.
   */
  public static final class InventoryGrpcServiceFutureStub
      extends io.grpc.stub.AbstractFutureStub<InventoryGrpcServiceFutureStub> {
    private InventoryGrpcServiceFutureStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected InventoryGrpcServiceFutureStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new InventoryGrpcServiceFutureStub(channel, callOptions);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<in.maithilart.common.grpc.inventory.BulkStockResponse> getBulkStocks(
        in.maithilart.common.grpc.inventory.BulkStockRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getGetBulkStocksMethod(), getCallOptions()), request);
    }
  }

  private static final int METHODID_GET_BULK_STOCKS = 0;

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
        case METHODID_GET_BULK_STOCKS:
          serviceImpl.getBulkStocks((in.maithilart.common.grpc.inventory.BulkStockRequest) request,
              (io.grpc.stub.StreamObserver<in.maithilart.common.grpc.inventory.BulkStockResponse>) responseObserver);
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
          getGetBulkStocksMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              in.maithilart.common.grpc.inventory.BulkStockRequest,
              in.maithilart.common.grpc.inventory.BulkStockResponse>(
                service, METHODID_GET_BULK_STOCKS)))
        .build();
  }

  private static abstract class InventoryGrpcServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoFileDescriptorSupplier, io.grpc.protobuf.ProtoServiceDescriptorSupplier {
    InventoryGrpcServiceBaseDescriptorSupplier() {}

    @java.lang.Override
    public com.google.protobuf.Descriptors.FileDescriptor getFileDescriptor() {
      return in.maithilart.common.grpc.inventory.InventoryProto.getDescriptor();
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.ServiceDescriptor getServiceDescriptor() {
      return getFileDescriptor().findServiceByName("InventoryGrpcService");
    }
  }

  private static final class InventoryGrpcServiceFileDescriptorSupplier
      extends InventoryGrpcServiceBaseDescriptorSupplier {
    InventoryGrpcServiceFileDescriptorSupplier() {}
  }

  private static final class InventoryGrpcServiceMethodDescriptorSupplier
      extends InventoryGrpcServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoMethodDescriptorSupplier {
    private final java.lang.String methodName;

    InventoryGrpcServiceMethodDescriptorSupplier(java.lang.String methodName) {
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
      synchronized (InventoryGrpcServiceGrpc.class) {
        result = serviceDescriptor;
        if (result == null) {
          serviceDescriptor = result = io.grpc.ServiceDescriptor.newBuilder(SERVICE_NAME)
              .setSchemaDescriptor(new InventoryGrpcServiceFileDescriptorSupplier())
              .addMethod(getGetBulkStocksMethod())
              .build();
        }
      }
    }
    return result;
  }
}
