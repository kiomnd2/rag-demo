package com.example.rag.dto;

import java.util.List;

public record AskResponse(
        String answer,
        List<String> sources
) {}
