package app.arbplay.odds.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;

/** A single shared password in front of the whole site (see {@link LoginInterceptor}). */
@Controller
public class LoginController {

    static final String SESSION_KEY = "authenticated";
    private static final Duration SESSION_LENGTH = Duration.ofHours(12);

    private final byte[] password;

    public LoginController(@Value("${app.password:advantage}") String password) {
        this.password = password.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/login")
    public String loginPage() {
        return "login";
    }

    @PostMapping("/login")
    public String login(@RequestParam(defaultValue = "") String password, HttpServletRequest request, Model model) {
        if (!MessageDigest.isEqual(this.password, password.getBytes(StandardCharsets.UTF_8))) {
            model.addAttribute("error", true);
            return "login";
        }
        HttpSession old = request.getSession(false);
        if (old != null) {
            old.invalidate(); // new session id after login
        }
        HttpSession session = request.getSession(true);
        session.setAttribute(SESSION_KEY, true);
        session.setMaxInactiveInterval((int) SESSION_LENGTH.toSeconds());
        return "redirect:/";
    }

    @GetMapping("/logout")
    public String logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return "redirect:/login";
    }
}
