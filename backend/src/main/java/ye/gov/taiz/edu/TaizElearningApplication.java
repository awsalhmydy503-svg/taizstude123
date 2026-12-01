package ye.gov.taiz.edu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@SpringBootApplication
@EnableAspectJAutoProxy
public class TaizElearningApplication {
    public static void main(String[] args) {
        SpringApplication.run(TaizElearningApplication.class, args);
    }
}
