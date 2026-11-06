# Local gRPC test identity

These public localhost test fixtures are copied from the existing Job Service test
identity in commit 3e2961d. The private key is intentionally public and is only used
by the in-process TLS transport test. Do not deploy this identity or use it for
production service authentication.
