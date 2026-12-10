package com.slicko.auth.dto.request;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record AssignRolesRequest(@NotEmpty List<String> roles, String reason) {}