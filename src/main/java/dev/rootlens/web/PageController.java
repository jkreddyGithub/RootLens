package dev.rootlens.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Developer pages from the submission: /dev console, /view, /visual. */
@Controller
public class PageController {

    @GetMapping("/dev")
    public String dev() {
        return "forward:/dev.html";
    }

    @GetMapping("/view")
    public String view() {
        return "forward:/view.html";
    }

    @GetMapping("/visual")
    public String visual() {
        return "forward:/visual.html";
    }
}
