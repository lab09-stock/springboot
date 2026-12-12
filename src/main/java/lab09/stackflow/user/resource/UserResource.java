package lab09.stackflow.user.resource;

import lab09.stackflow.user.dto.UserResponse;
import lab09.stackflow.user.services.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserResource {

    private final UserService userService;

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER') or @userSecurity.isOwner(#id, authentication)")
    public ResponseEntity<UserResponse> findById(@PathVariable UUID id){
        return ResponseEntity.ok(userService.findById(id));
    }

    @GetMapping
    public ResponseEntity<?> findAll(
            @RequestParam(required = false) Integer size,
            @RequestParam(defaultValue = "0") int page) {

        if (size == null) {
            return ResponseEntity.ok(userService.findAll());
        }

        Pageable pageable = PageRequest.of(page, size);

        return ResponseEntity.ok(userService.findAll(pageable));
    }
}
