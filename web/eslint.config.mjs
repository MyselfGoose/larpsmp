import next from "eslint-config-next";

// eslint-config-next v16 ships a native flat config array (core-web-vitals + typescript).
const eslintConfig = [
  ...next,
  {
    ignores: [".next/**", ".next-prod/**", "e2e/.auth/**", "node_modules/**", "next-env.d.ts"],
  },
];

export default eslintConfig;
