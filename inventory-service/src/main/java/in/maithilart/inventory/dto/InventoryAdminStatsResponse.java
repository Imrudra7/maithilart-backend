package in.maithilart.inventory.dto;

public class InventoryAdminStatsResponse {

	private long totalVariants;

	private long lowStockVariants;

	private long outOfStockVariants;

	private long reservedVariants;

	public long getTotalVariants() {
		return totalVariants;
	}

	public void setTotalVariants(long totalVariants) {
		this.totalVariants = totalVariants;
	}

	public long getLowStockVariants() {
		return lowStockVariants;
	}

	public void setLowStockVariants(long lowStockVariants) {
		this.lowStockVariants = lowStockVariants;
	}

	public long getOutOfStockVariants() {
		return outOfStockVariants;
	}

	public void setOutOfStockVariants(long outOfStockVariants) {
		this.outOfStockVariants = outOfStockVariants;
	}

	public long getReservedVariants() {
		return reservedVariants;
	}

	public void setReservedVariants(long reservedVariants) {
		this.reservedVariants = reservedVariants;
	}
}
