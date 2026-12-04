package in.maithilart.notification.provider.email.brevo.dto;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class BrevoContact {

    private String name;

    private String email;

    public BrevoContact() {
    }

    public BrevoContact(String email) {
        this.email = email;
    }

    public BrevoContact(String name, String email) {
        this.name = name;
        this.email = email;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }
}