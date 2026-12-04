package in.maithilart.notification.entity.template;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "push_template", schema = "notification")
public class PushTemplate {

    @Id
    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "body", nullable = false, length = 2000)
    private String body;

    @Column(name = "image_url", length = 2000)
    private String imageUrl;

    @Column(name = "deep_link", length = 2000)
    private String deepLink;

    public PushTemplate() {
    }

	public UUID getTemplateId() {
		return templateId;
	}

	public void setTemplateId(UUID templateId) {
		this.templateId = templateId;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getBody() {
		return body;
	}

	public void setBody(String body) {
		this.body = body;
	}

	public String getImageUrl() {
		return imageUrl;
	}

	public void setImageUrl(String imageUrl) {
		this.imageUrl = imageUrl;
	}

	public String getDeepLink() {
		return deepLink;
	}

	public void setDeepLink(String deepLink) {
		this.deepLink = deepLink;
	}

    // getters and setters
    
    
}