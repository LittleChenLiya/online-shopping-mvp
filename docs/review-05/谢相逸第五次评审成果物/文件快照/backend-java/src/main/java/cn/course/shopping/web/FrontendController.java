package cn.course.shopping.web;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** 只开放显式注册的前端页面和资源。 */
@RestController
public class FrontendController {
    @GetMapping({"/challenge-c", "/challenge-c/"}) public ResponseEntity<ClassPathResource> challengeC() { return file("challenge-c.html", "text/html;charset=UTF-8"); }
    @GetMapping("/challenge-c.js") public ResponseEntity<ClassPathResource> challengeCScript() { return file("challenge-c.js", "text/javascript;charset=UTF-8"); }
    @GetMapping({"/challenge-b", "/challenge-b/"}) public ResponseEntity<ClassPathResource> challengeB() { return file("challenge-b.html", "text/html;charset=UTF-8"); }
    @GetMapping("/challenge-b.js") public ResponseEntity<ClassPathResource> challengeBScript() { return file("challenge-b.js", "text/javascript;charset=UTF-8"); }

    @GetMapping({"/challenge-a", "/challenge-a/"}) public ResponseEntity<ClassPathResource> challenge() { return file("challenge-a.html", "text/html;charset=UTF-8"); }
    @GetMapping("/challenge-a.js") public ResponseEntity<ClassPathResource> challengeScript() { return file("challenge-a.js", "text/javascript;charset=UTF-8"); }
    @GetMapping("/challenge-a.css") public ResponseEntity<ClassPathResource> challengeStyle() { return file("challenge-a.css", "text/css;charset=UTF-8"); }
    @GetMapping({"/", "/index.html"}) public ResponseEntity<ClassPathResource> index() { return file("index.html", "text/html;charset=UTF-8"); }
    @GetMapping("/app.js") public ResponseEntity<ClassPathResource> app() { return file("app.js", "text/javascript;charset=UTF-8"); }
    @GetMapping("/api.js") public ResponseEntity<ClassPathResource> api() { return file("api.js", "text/javascript;charset=UTF-8"); }
    @GetMapping("/style.css") public ResponseEntity<ClassPathResource> style() { return file("style.css", "text/css;charset=UTF-8"); }
    private ResponseEntity<ClassPathResource> file(String name, String mime) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(mime)).body(new ClassPathResource("static/" + name));
    }
}
