package com.example.app;

import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(Application.class);
        // 시작 배너(banner.txt)에서 ${app.tomcat.version} 으로 읽을 수 있게 기본 속성으로 등록
        // 배너는 서버가 뜨기 전에 출력되므로, 톰캣 객체가 만들어지기 전에 버전을 미리 알아내야 함
        // Map.<String, Object>of : setDefaultProperties 가 Map<String, Object> 를 요구해서 타입을 명시
        app.setDefaultProperties(Map.<String, Object>of("app.tomcat.version", tomcatVersion()));
        app.run(args);
    }

    /**
     * 사용 중인 톰캣 버전. 톰캣 클래스를 직접 import 하지 않고 이름으로 찾음(리플렉션):
     * 나중에 톰캣을 다른 웹 서버로 바꾸거나 이름이 바뀌어도 컴파일이 깨지지 않고 앱이 정상 기동함
     */
    private static String tomcatVersion() {
        try {
            // ServerInfo.getServerInfo() 는 "Apache Tomcat/11.0.8" 같은 문자열을 돌려줌
            Object info = Class.forName("org.apache.catalina.util.ServerInfo").getMethod("getServerInfo").invoke(null);
            String text = String.valueOf(info);
            int slash = text.indexOf('/');
            return slash >= 0 ? text.substring(slash + 1) : text;   // "/" 뒤의 숫자 부분만 사용
        } catch (ReflectiveOperationException | LinkageError e) {
            // 한글을 쓰지 않는 이유: 로그 파일의 글자 인코딩이 환경마다 달라 깨질 수 있음
            return "unknown";
        }
    }
}
