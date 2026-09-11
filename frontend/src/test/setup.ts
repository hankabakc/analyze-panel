import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach } from "vitest";

// Her testten sonra DOM temizlenir; testler birbirinin çıktısını görmez (IST-08 §1.1).
afterEach(() => {
  cleanup();
});
