import { createTheme } from '@mantine/core';
export const theme = createTheme({
    primaryColor: 'teal',
    primaryShade: 6,
    fontFamily: 'Inter, Noto Sans Arabic, sans-serif',
    fontFamilyMonospace: 'monospace',
    headings: {
        fontFamily: 'Inter, Noto Sans Arabic, sans-serif',
    },
    colors: {
        teal: [
            '#e6fcf5',
            '#c3fae8',
            '#96f2d7',
            '#63e6be',
            '#38d9a9',
            '#20c997',
            '#12b886',
            '#0ca678',
            '#099268',
            '#087f5b',
        ],
    },
    defaultRadius: 'md',
    components: {
        Button: {
            defaultProps: {
                size: 'md',
            },
        },
        TextInput: {
            defaultProps: {
                size: 'md',
            },
        },
        PasswordInput: {
            defaultProps: {
                size: 'md',
            },
        },
        Select: {
            defaultProps: {
                size: 'md',
            },
        },
    },
});
