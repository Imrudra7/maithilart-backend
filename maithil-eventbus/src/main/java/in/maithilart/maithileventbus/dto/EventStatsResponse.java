package in.maithilart.maithileventbus.dto;

public class EventStatsResponse {
	private long pendingDispatch;
	private long dispatched;
	private long deliveryPending;
	private long deliverySuccess;
	private long deliveryDeadLetter;
	private long deliveryInProgress;

	public long getPendingDispatch() { return pendingDispatch; }
	public void setPendingDispatch(long pendingDispatch) { this.pendingDispatch = pendingDispatch; }
	public long getDispatched() { return dispatched; }
	public void setDispatched(long dispatched) { this.dispatched = dispatched; }
	public long getDeliveryPending() { return deliveryPending; }
	public void setDeliveryPending(long deliveryPending) { this.deliveryPending = deliveryPending; }
	public long getDeliverySuccess() { return deliverySuccess; }
	public void setDeliverySuccess(long deliverySuccess) { this.deliverySuccess = deliverySuccess; }
	public long getDeliveryDeadLetter() { return deliveryDeadLetter; }
	public void setDeliveryDeadLetter(long deliveryDeadLetter) { this.deliveryDeadLetter = deliveryDeadLetter; }
	public long getDeliveryInProgress() { return deliveryInProgress; }
	public void setDeliveryInProgress(long deliveryInProgress) { this.deliveryInProgress = deliveryInProgress; }
}
