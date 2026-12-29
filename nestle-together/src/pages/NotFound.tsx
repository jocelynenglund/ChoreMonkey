import { useLocation } from "react-router-dom";
import { useEffect } from "react";
import { MonkeyMark } from "@/components/MonkeyMark";

const NotFound = () => {
  const location = useLocation();

  useEffect(() => {
    console.error("404 Error: User attempted to access non-existent route:", location.pathname);
  }, [location.pathname]);

  return (
    <div className="flex min-h-screen items-center justify-center px-4">
      <div className="text-center">
        <MonkeyMark className="mx-auto mb-4 h-24 w-24" />
        <h1 className="mb-4 text-5xl font-extrabold">404</h1>
        <p className="mb-4 text-xl text-muted-foreground">Oops! Page not found</p>
        <a href="/" className="inline-flex min-h-11 items-center font-extrabold underline underline-offset-4">
          Return to Home
        </a>
      </div>
    </div>
  );
};

export default NotFound;
