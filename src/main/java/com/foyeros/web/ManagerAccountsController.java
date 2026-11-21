package com.foyeros.web;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.foyeros.security.AppUserDetails;
import com.foyeros.user.AccountService;
import com.foyeros.user.AccountService.Issued;
import com.foyeros.user.Role;

/**
 * The manager's account screen: create staff and handyman accounts, reset passwords, deactivate and
 * reactivate. Under /manager, so only managers reach it.
 *
 * A temporary password is shown once, on the page the manager lands on right after the action, and then
 * it is gone: it is held in the session only for that one redirect and the database keeps only its hash.
 */
@Controller
@RequestMapping("/manager/accounts")
public class ManagerAccountsController {

    private final AccountService accounts;

    public ManagerAccountsController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    public String list(@AuthenticationPrincipal AppUserDetails user, Model model) {
        model.addAttribute("accounts", accounts.list(user.getBuildingId()));
        model.addAttribute("residentAccounts", accounts.listResidentAccounts(user.getBuildingId()));
        model.addAttribute("activity", accounts.recentActivity(user.getBuildingId()));
        return "manager/accounts";
    }

    /** Creates a resident's sign-in from their registry record (it uses the email address on that record). */
    @PostMapping("/residents/{residentId}/create")
    public String createResident(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID residentId,
                                 RedirectAttributes redirect) {
        try {
            showOnce(redirect, accounts.createResidentAccount(user.getBuildingId(), user.getId(), residentId));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/accounts";
    }

    @PostMapping
    public String create(@AuthenticationPrincipal AppUserDetails user,
                         @RequestParam(defaultValue = "") String name,
                         @RequestParam(defaultValue = "") String email,
                         @RequestParam(defaultValue = "") String role,
                         RedirectAttributes redirect) {
        try {
            Issued issued = accounts.create(user.getBuildingId(), user.getId(), name, email, parseRole(role));
            showOnce(redirect, issued);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/accounts";
    }

    @PostMapping("/{id}/reset-password")
    public String resetPassword(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                                RedirectAttributes redirect) {
        try {
            showOnce(redirect, accounts.resetPassword(user.getBuildingId(), user.getId(), id));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/accounts";
    }

    @PostMapping("/{id}/deactivate")
    public String deactivate(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                             RedirectAttributes redirect) {
        try {
            accounts.deactivate(user.getBuildingId(), user.getId(), id);
            redirect.addFlashAttribute("message", "Deactivated. They are signed out immediately.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/accounts";
    }

    @PostMapping("/{id}/reactivate")
    public String reactivate(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                             RedirectAttributes redirect) {
        try {
            showOnce(redirect, accounts.reactivate(user.getBuildingId(), user.getId(), id));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/accounts";
    }

    private static void showOnce(RedirectAttributes redirect, Issued issued) {
        redirect.addFlashAttribute("passwordFor", issued.accountName());
        redirect.addFlashAttribute("temporaryPassword", issued.temporaryPassword());
    }

    private static Role parseRole(String role) {
        try {
            return Role.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Choose staff or handyman.", e);
        }
    }
}
