package campuslife.com.ms_event_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class MsEventServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(MsEventServiceApplication.class, args);
	}

}
