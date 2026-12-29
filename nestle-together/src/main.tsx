import { createRoot } from "react-dom/client";
import App from "./App.tsx";
import { useAppStore } from "./features/store";
import { connectNativeApp } from "./lib/nativeBridge";
import { reloadOnNewVersion } from "./lib/reloadOnNewVersion";
import "@fontsource/baloo-2/latin-600.css";
import "@fontsource/baloo-2/latin-ext-600.css";
import "@fontsource/baloo-2/latin-700.css";
import "@fontsource/baloo-2/latin-ext-700.css";
import "@fontsource/baloo-2/latin-800.css";
import "@fontsource/baloo-2/latin-ext-800.css";
import "@fontsource/nunito/latin-400.css";
import "@fontsource/nunito/latin-ext-400.css";
import "@fontsource/nunito/latin-500.css";
import "@fontsource/nunito/latin-ext-500.css";
import "@fontsource/nunito/latin-600.css";
import "@fontsource/nunito/latin-ext-600.css";
import "@fontsource/nunito/latin-700.css";
import "@fontsource/nunito/latin-ext-700.css";
import "@fontsource/nunito/latin-800.css";
import "@fontsource/nunito/latin-ext-800.css";
import "./index.css";

connectNativeApp(useAppStore);
reloadOnNewVersion();

createRoot(document.getElementById("root")!).render(<App />);
