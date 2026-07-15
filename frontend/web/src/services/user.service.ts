import { apiClient } from "./api";
import { User } from "./auth.service";
import { useAuthStore } from "@/stores/auth-store";

class UserService {
  async getProfile(): Promise<User> {
    const response = await apiClient.get<User>("/users/profile");
    return response.data;
  }

  async updateProfile(data: Partial<User>): Promise<User> {
    const response = await apiClient.put<User>("/users/profile", data);

    const currentUser = useAuthStore.getState().user;
    const nextUser = {
      ...(currentUser ?? {}),
      ...response.data,
    } as User;

    useAuthStore.getState().setUser(nextUser);
    if (typeof window !== "undefined") {
      localStorage.removeItem("currentUser");
    }

    return response.data;
  }

  async getAllUsers(): Promise<User[]> {
    const response = await apiClient.get<User[]>("/users");
    return response.data;
  }
}

export const userService = new UserService();
