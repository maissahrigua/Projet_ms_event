package campuslife.com.ms_event_service.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "ms-student-service", url = "${services.student.url:http://localhost:3000}")
public interface StudentClient {
    @GetMapping("/students/{id}")
    StudentInfo getStudent(@PathVariable("id") Long id);

    record StudentInfo(Long id, String nom, String prenom, String email, String statut) {}
}
