package in.maithilart.maithileventbus;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class MaithilEventbusApplication {

	public static void main(String[] args) {
		SpringApplication.run(MaithilEventbusApplication.class, args);
	}

}
