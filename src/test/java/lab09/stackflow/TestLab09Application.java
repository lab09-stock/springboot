package lab09.stackflow;

import org.springframework.boot.SpringApplication;

public class TestLab09Application {

    public static void main(String[] args) {
        SpringApplication.from(Lab09Application::main).with(TestcontainersConfiguration.class).run(args);
    }

}
