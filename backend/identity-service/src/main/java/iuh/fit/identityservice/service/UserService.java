package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.response.UserDTO;
import iuh.fit.identityservice.mapper.UserMapper;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.repository.UserRepository;
import org.springframework.stereotype.Service;

@Service
public class UserService {
    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserDTO getUser(String email) {
        User user = userRepository.findUserByEmail(email).orElse(null);
        if (user == null) {
            return null;
        }
        return UserMapper.toUserDTO(user);
    }

    public UserDTO getUserById(String id) {
        User user = userRepository.findById(id).orElse(null);
        if (user == null) {
            return null;
        }
        return UserMapper.toUserDTO(user);
    }
}
