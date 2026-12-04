package in.maithilart.common.batch;

public class BatchBeanDescriptor {

	private String beanName;
	private String className;
	private String description;

	public BatchBeanDescriptor() {
	}

	public BatchBeanDescriptor(String beanName, String className, String description) {
		this.beanName = beanName;
		this.className = className;
		this.description = description;
	}

	public String getBeanName() {
		return beanName;
	}

	public void setBeanName(String beanName) {
		this.beanName = beanName;
	}

	public String getClassName() {
		return className;
	}

	public void setClassName(String className) {
		this.className = className;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}
}
