package vn.musicbox.identity.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import vn.musicbox.identity.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    /** Case-insensitive email (unique index users_email_uq on lower(email)). */
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);
}
