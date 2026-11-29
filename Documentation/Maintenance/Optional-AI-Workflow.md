# Optional AI-assisted application development

The normal maintenance and release workflow is documented separately in this handbook. A coding assistant is optional, not a dependency of the application, build or release process.

1. Read the relevant project source, license, README, build workflow and tests yourself. Define target platform, scope, acceptance criteria and constraints before asking for suggestions.
2. Provide a small relevant excerpt or an isolated local working copy; do not send private keys, credentials, personal data, private app databases, or unpublished third-party code to a service.
3. Ask for a minimal proposed change, rationale, edge cases and tests. Review the diff line by line; check dependency names, APIs, licensing, permissions and security assumptions against official documentation.
4. Compile and run the same checks as a manual implementation. Verify behavior on real target devices. Treat generated suggestions as untrusted until inspected. Reject fabricated test results, unsupported compatibility claims and code that bypasses platform safeguards.
5. Keep a human-readable changelog, test evidence and immutable package checksums. Do not let an assistant publish an unverified build or make irreversible changes unattended.
6. For a new Android app, create a standard Gradle project in Android Studio, choose the correct minSdk and package name, implement UI and platform permissions, add tests, build, sign and check on the intended device. For Windows/Linux, use the normal Python/Tkinter/PyInstaller workflow and platform-specific QA.
7. The existing Python-to-APK-AI-Toolkit and DedSec Project Docs contain reusable optional reference material. Keep them for future development. Use the ordinary maintenance guide as the starting point, regardless of whether an assistant is used.

These instructions describe an optional method, not a claim about authorship or provenance of existing applications. Retain accurate license, copyright and attribution notices.
