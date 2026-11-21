package com.foyeros.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.foyeros.security.AppUserDetails;
import com.foyeros.user.PasswordService;

/**
 * The page where any signed-in person changes their own password. A person who still has a temporary
 * password is sent here by AccountStatusFilter and cannot reach anything else until they use it.
 *
 * After a successful change the session is ended and the person signs in again with the new password.
 * That proves they know it, and it ends any other session that was using the old one.
 */
@Controller
public class PasswordController {

    private final PasswordService passwords;

    public PasswordController(PasswordService passwords) {
        this.passwords = passwords;
    }

    @GetMapping("/password")
    public String form(@AuthenticationPrincipal AppUserDetails user, Model model) {
        model.addAttribute("mustChange", passwords.mustChange(user.getId()));
        return "password";
    }

    @PostMapping("/password")
    public String change(@AuthenticationPrincipal AppUserDetails user, HttpServletRequest request,
                         @RequestParam(defaultValue = "") String currentPassword,
                         @RequestParam(defaultValue = "") String newPassword,
                         @RequestParam(defaultValue = "") String confirmation,
                         Model model) {
        try {
            passwords.change(user.getId(), currentPassword, newPassword, confirmation);
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("mustChange", passwords.mustChange(user.getId()));
            return "password"; // shown again, with the reason; the typed passwords are not sent back
        }
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return "redirect:/login?changed";
    }
}
