package com.botillon.flowscribe.link;

interface IShell {
    void destroy() = 16777114;
    String run(String command) = 1;
}
