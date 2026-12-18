// User account and settings, including whether course access has been explicitly selected.
package com.arabicquest.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String username;

    @JsonIgnore
    @Column(nullable = false)
    private String password;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @JsonIgnore
    @Column(name = "token_version")
    private Integer tokenVersion = 0;

    @JsonIgnore
    @Column(name = "credentials_customized")
    private Boolean credentialsCustomized = false;

    @Column(name = "beta_tester")
    private Boolean betaTester = false;

    @Column(name = "enabled")
    private Boolean enabled = true;

    @Column(name = "must_change_password")
    private Boolean mustChangePassword = false;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @JsonIgnore
    @Column(name = "course_selection_saved")
    private Boolean courseSelectionSaved;

    @JsonIgnore
    public boolean isCourseSelectionSaved() { return Boolean.TRUE.equals(courseSelectionSaved); }
    public void markCourseSelectionSaved() { courseSelectionSaved = true; }

    public User() {
    }

    public User(String username, String password, String fullName, Role role) {
        this.username = username;
        this.password = password;
        this.fullName = fullName;
        this.role = role;
        this.tokenVersion = 0;
        this.enabled = true;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.tokenVersion == null) {
            this.tokenVersion = 0;
        }
        if (this.credentialsCustomized == null) {
            this.credentialsCustomized = false;
        }
        if (this.betaTester == null) {
            this.betaTester = false;
        }
        if (this.enabled == null) {
            this.enabled = true;
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public int getTokenVersion() {
        return tokenVersion == null ? 0 : tokenVersion;
    }

    public void setTokenVersion(Integer tokenVersion) {
        this.tokenVersion = tokenVersion;
    }

    public void incrementTokenVersion() {
        this.tokenVersion = getTokenVersion() + 1;
    }

    public boolean isCredentialsCustomized() {
        return Boolean.TRUE.equals(credentialsCustomized);
    }

    public void setCredentialsCustomized(Boolean credentialsCustomized) {
        this.credentialsCustomized = credentialsCustomized;
    }

    public boolean isBetaTester() {
        return Boolean.TRUE.equals(betaTester);
    }

    public void setBetaTester(Boolean betaTester) {
        this.betaTester = betaTester;
    }

    public boolean hasBetaAccess() {
        return this.role == Role.ROLE_ADMIN;
    }

    public boolean isEnabled() {
        return enabled == null || Boolean.TRUE.equals(enabled);
    }

    public Boolean getEnabled() {
        return enabled == null ? Boolean.TRUE : enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isMustChangePassword() {
        return Boolean.TRUE.equals(mustChangePassword);
    }

    public Boolean getMustChangePassword() {
        return mustChangePassword != null ? mustChangePassword : Boolean.FALSE;
    }

    public void setMustChangePassword(Boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword != null ? mustChangePassword : Boolean.FALSE;
    }

    public LocalDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(LocalDateTime lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
